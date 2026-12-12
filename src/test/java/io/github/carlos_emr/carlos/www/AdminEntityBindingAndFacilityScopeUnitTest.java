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
package io.github.carlos_emr.carlos.www;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.el.ELManager;
import jakarta.el.ELProcessor;
import jakarta.persistence.Entity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityMessageDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dto.ClinicFormDto;
import io.github.carlos_emr.carlos.commn.dto.FacilityFormDto;
import io.github.carlos_emr.carlos.commn.dto.FacilityMessageFormDto;
import io.github.carlos_emr.carlos.commn.dto.IssueAdminFormDto;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.FacilityMessage;
import io.github.carlos_emr.carlos.commn.web.ClinicManage2Action;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.services.IssueAdminManager;
import io.github.carlos_emr.carlos.services.LookupManager;
import io.github.carlos_emr.carlos.services.OrganizationMessageManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying AUTH20-MED-07 (#6649):
 * <ul>
 *   <li>All five admin actions bind flat non-entity DTOs instead of JPA {@code @Entity} types.</li>
 *   <li>{@link OrganizationMessage2Action} enforces strict {@code currentFacility} isolation.</li>
 *   <li>{@link ClinicManage2Action} enforces POST on {@code method=update} and updates only the managed clinic row.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("web")
@Tag("security")
@Tag("admin")
@DisplayName("Admin DTO binding, cross-facility message scoping, and ClinicManage POST guard (#6649)")
class AdminEntityBindingAndFacilityScopeUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private OrganizationMessageManager organizationMessageManager;
    private FacilityDao facilityDao;
    private FacilityMessageDao facilityMessageDao;
    private ProgramManager programManager;
    private ProgramManager2 programManager2;
    private IssueAdminManager issueAdminManager;
    private SecRoleDao secRoleDao;
    private ClinicDAO clinicDAO;
    private EFormDao eFormDao;

    private LoggedInInfo loggedInInfo;
    private Facility facilityOne;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletCtx;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        organizationMessageManager = createAndRegisterMock(OrganizationMessageManager.class);
        facilityDao = createAndRegisterMock(FacilityDao.class);
        facilityMessageDao = createAndRegisterMock(FacilityMessageDao.class);
        programManager = createAndRegisterMock(ProgramManager.class);
        programManager2 = createAndRegisterMock(ProgramManager2.class);
        issueAdminManager = createAndRegisterMock(IssueAdminManager.class);
        secRoleDao = createAndRegisterMock(SecRoleDao.class);
        clinicDAO = createAndRegisterMock(ClinicDAO.class);
        eFormDao = createAndRegisterMock(EFormDao.class);
        createAndRegisterMock(AdmissionDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(LookupManager.class);

        facilityOne = new Facility("FAKE Clinic One", "Primary test clinic");
        facilityOne.setId(1);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(loggedInInfo.getCurrentFacility()).thenReturn(facilityOne);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)).thenReturn(true);

        request = new MockHttpServletRequest("POST", "/FacilityMessage");
        request.getSession().setAttribute("currentFacility", facilityOne);
        response = new MockHttpServletResponse();
        servletCtx = mockStatic(ServletActionContext.class);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletCtx.close();
    }

    @Test
    @DisplayName("should bind non-entity DTO types on all five Struts actions")
    void shouldBindNonEntityDtoTypes_onAllFiveAdminActions() throws Exception {
        assertThat(OrganizationMessage2Action.class.getMethod("getFacility_message").getReturnType())
                .isEqualTo(FacilityMessageFormDto.class)
                .satisfies(type -> assertThat(type.isAnnotationPresent(Entity.class)).isFalse());
        assertThat(io.github.carlos_emr.carlos.facility.FacilityManager2Action.class.getMethod("getFacility").getReturnType())
                .isEqualTo(FacilityFormDto.class)
                .satisfies(type -> assertThat(type.isAnnotationPresent(Entity.class)).isFalse());
        assertThat(io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action.class.getMethod("getFacility").getReturnType())
                .isEqualTo(FacilityFormDto.class)
                .satisfies(type -> assertThat(type.isAnnotationPresent(Entity.class)).isFalse());
        assertThat(IssueAdmin2Action.class.getMethod("getIssueAdmin").getReturnType())
                .isEqualTo(IssueAdminFormDto.class)
                .satisfies(type -> assertThat(type.isAnnotationPresent(Entity.class)).isFalse());
        assertThat(ClinicManage2Action.class.getMethod("getClinic").getReturnType())
                .isEqualTo(ClinicFormDto.class)
                .satisfies(type -> assertThat(type.isAnnotationPresent(Entity.class)).isFalse());
    }

    @Test
    @DisplayName("should refuse cross-facility read in OrganizationMessage2Action.edit()")
    void shouldRefuseCrossFacilityEdit_inOrganizationMessage2Action() {
        FacilityMessage otherFacilityMsg = new FacilityMessage();
        otherFacilityMsg.setId(99);
        otherFacilityMsg.setFacilityId(2);
        otherFacilityMsg.setMessage("Other clinic notice");
        when(organizationMessageManager.getMessage("99")).thenReturn(otherFacilityMsg);

        request.setMethod("GET");
        request.setParameter("method", "edit");
        request.setParameter("id", "99");

        OrganizationMessage2Action action = new OrganizationMessage2Action();
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("facility scope");
    }

    @Test
    @DisplayName("should refuse cross-facility facilityId or message id overwrite in OrganizationMessage2Action.save()")
    void shouldRefuseCrossFacilitySave_inOrganizationMessage2Action() {
        request.setMethod("POST");
        request.setParameter("method", "save");

        // Attempt 1: forged facilityId=2
        OrganizationMessage2Action forgedFacility = new OrganizationMessage2Action();
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        dto.setFacilityId(2);
        dto.setMessage("Injected notice");
        forgedFacility.setFacility_message(dto);
        assertThatThrownBy(forgedFacility::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("facility scope");

        // Attempt 2: forged existing message id belonging to facility 2
        FacilityMessage foreign = new FacilityMessage();
        foreign.setId(55);
        foreign.setFacilityId(2);
        when(organizationMessageManager.getMessage("55")).thenReturn(foreign);

        OrganizationMessage2Action forgedId = new OrganizationMessage2Action();
        FacilityMessageFormDto dto2 = new FacilityMessageFormDto();
        dto2.setId(55);
        dto2.setFacilityId(1);
        dto2.setMessage("Overwrite attempt");
        forgedId.setFacility_message(dto2);
        assertThatThrownBy(forgedId::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("facility scope");

        verify(organizationMessageManager, never()).saveFacilityMessage(any());
    }

    @Test
    @DisplayName("should save new message bound strictly to currentFacility in OrganizationMessage2Action")
    void shouldPersistCurrentFacilityMessage_whenDtoIsValid() {
        Program ownedProgram = new Program();
        ownedProgram.setId(7);
        when(programManager.getPrograms(1)).thenReturn(List.of(ownedProgram));
        when(facilityDao.find(1)).thenReturn(facilityOne);
        when(organizationMessageManager.getMessagesByFacilityIdOrNull(1)).thenReturn(List.of());

        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("expiry_hour", "14");
        request.setParameter("expiry_minute", "30");

        OrganizationMessage2Action action = new OrganizationMessage2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        dto.setMessage("Clinic hours updated");
        dto.setExpiry_day("2027-01-15");
        dto.setProgramId(7);
        action.setFacility_message(dto);

        assertThat(action.execute()).isEqualTo("list");

        ArgumentCaptor<FacilityMessage> saved = ArgumentCaptor.forClass(FacilityMessage.class);
        verify(organizationMessageManager).saveFacilityMessage(saved.capture());
        assertThat(saved.getValue().getFacilityId()).isEqualTo(1);
        assertThat(saved.getValue().getFacilityName()).isEqualTo("FAKE Clinic One");
        assertThat(saved.getValue().getProgramId()).isEqualTo(7);
        assertThat(saved.getValue().getMessage()).isEqualTo("Clinic hours updated");
    }

    @Test
    @DisplayName("should save an all-facilities message when the form submits the blank facility option")
    void shouldPersistGlobalMessage_whenFacilityIdIsZero() {
        when(organizationMessageManager.getMessagesByFacilityIdOrNull(1)).thenReturn(List.of());
        request.setMethod("POST");
        request.setParameter("method", "save");

        OrganizationMessage2Action action = new OrganizationMessage2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        dto.setFacilityId(0);
        dto.setMessage("Closed for the holiday");
        action.setFacility_message(dto);

        assertThat(action.execute()).isEqualTo("list");

        ArgumentCaptor<FacilityMessage> saved = ArgumentCaptor.forClass(FacilityMessage.class);
        verify(organizationMessageManager).saveFacilityMessage(saved.capture());
        assertThat(saved.getValue().getFacilityId()).isEqualTo(0);
        assertThat(saved.getValue().getFacilityName()).isEmpty();
    }

    @Test
    @DisplayName("should let the current facility's administrator open and update an all-facilities message")
    void shouldEditAndUpdateGlobalMessage_whenMessageHasNoFacility() {
        FacilityMessage global = new FacilityMessage();
        global.setId(31);
        global.setFacilityId(0);
        global.setMessage("Network maintenance");
        when(organizationMessageManager.getMessage("31")).thenReturn(global);
        FacilityMessage legacyGlobal = new FacilityMessage();
        legacyGlobal.setId(32);
        legacyGlobal.setFacilityId(null);
        when(organizationMessageManager.getMessage("32")).thenReturn(legacyGlobal);
        when(organizationMessageManager.getMessagesByFacilityIdOrNull(1)).thenReturn(List.of());

        OrganizationMessage2Action action = new OrganizationMessage2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };
        request.setParameter("method", "edit");
        request.setParameter("id", "31");
        assertThat(action.execute()).isEqualTo("edit");
        assertThat(action.getFacility_message().getId()).isEqualTo(31);
        request.setParameter("id", "32");
        assertThat(action.execute()).isEqualTo("edit");
        assertThat(action.getFacility_message().getId()).isEqualTo(32);

        request.setMethod("POST");
        request.setParameter("method", "save");
        request.removeParameter("id");
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        dto.setId(31);
        dto.setFacilityId(0);
        dto.setMessage("Network maintenance tonight");
        action.setFacility_message(dto);
        assertThat(action.execute()).isEqualTo("list");

        ArgumentCaptor<FacilityMessage> saved = ArgumentCaptor.forClass(FacilityMessage.class);
        verify(organizationMessageManager).saveFacilityMessage(saved.capture());
        assertThat(saved.getValue()).isSameAs(global);
        assertThat(saved.getValue().getFacilityId()).isEqualTo(0);
        assertThat(saved.getValue().getMessage()).isEqualTo("Network maintenance tonight");
    }

    @Test
    @DisplayName("should refuse to open another facility's message even though all-facilities messages are editable")
    void shouldRefuseEdit_whenMessageBelongsToAnotherFacility() {
        FacilityMessage foreign = new FacilityMessage();
        foreign.setId(33);
        foreign.setFacilityId(2);
        when(organizationMessageManager.getMessage("33")).thenReturn(foreign);

        OrganizationMessage2Action action = new OrganizationMessage2Action();
        request.setParameter("method", "edit");
        request.setParameter("id", "33");

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("facility scope");
        assertThat(action.getFacility_message().getId()).isNull();
        assertThat(action.getFacility_message().getMessage()).isNull();
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
            "expiry_day, 2027-13-45",
            "expiry_day, tomorrow",
            "expiry_hour, 24",
            "expiry_hour, -1",
            "expiry_hour, 9am",
            "expiry_minute, 60",
            "expiry_minute, x",
            "expiry_minute, 0005"
    })
    @DisplayName("should answer 400 and save nothing when an expiry field is malformed")
    void shouldRejectMalformedExpiry_withBadRequest(String field, String value) {
        request.setMethod("POST");
        request.setParameter("method", "save");

        OrganizationMessage2Action action = new OrganizationMessage2Action();
        FacilityMessageFormDto dto = new FacilityMessageFormDto();
        dto.setMessage("Clinic hours updated");
        switch (field) {
            case "expiry_day" -> dto.setExpiry_day(value);
            case "expiry_hour" -> dto.setExpiry_hour(value);
            default -> dto.setExpiry_minute(value);
        }
        action.setFacility_message(dto);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(organizationMessageManager, never()).saveFacilityMessage(any());
    }

    @Test
    @DisplayName("should preserve non-allowlisted entity fields when updating via PMmodule FacilityManager2Action")
    void shouldPreserveNonAllowlistedFields_whenUpdatingFacility() {
        Facility managed = new Facility("Old Name", "Old Desc");
        managed.setId(5);
        managed.setDisabled(false);
        when(facilityDao.find((Object) Integer.valueOf(5))).thenReturn(managed);
        when(facilityDao.findAll(true)).thenReturn(List.of(managed));

        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("facility.hic", "on");
        io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action action =
                new io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action() {
                    @Override
                    public String getText(String key, String defaultValue) {
                        return key;
                    }
                };
        FacilityFormDto dto = new FacilityFormDto();
        dto.setId(5);
        dto.setName("Updated Name");
        dto.setDescription("Updated Desc");
        action.setFacility(dto);

        assertThat(action.execute()).isEqualTo("list");
        verify(facilityDao).merge(managed);
        assertThat(managed.getName()).isEqualTo("Updated Name");
        assertThat(managed.isHic()).isTrue();
        assertThat(managed.isDisabled()).isFalse();
    }

    @Test
    @DisplayName("should preserve non-allowlisted Issue fields when updating via IssueAdmin2Action")
    void shouldPreserveNonAllowlistedFields_whenUpdatingIssue() {
        Issue managed = new Issue();
        managed.setId(11L);
        managed.setCode("OLD_CODE");
        managed.setType(Issue.SYSTEM);
        managed.setPriority("high");
        managed.setSortOrderId(9);
        when(issueAdminManager.getIssueAdmin("11")).thenReturn(managed);
        when(issueAdminManager.getIssueAdmins()).thenReturn(List.of(managed));

        request.setMethod("POST");
        request.setParameter("method", "save");
        IssueAdmin2Action action = new IssueAdmin2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };
        IssueAdminFormDto dto = new IssueAdminFormDto();
        dto.setId(11L);
        dto.setCode("NEW_CODE");
        dto.setDescription("Updated description");
        dto.setRole("doctor");
        action.setIssueAdmin(dto);

        assertThat(action.execute()).isEqualTo("list");
        verify(issueAdminManager).saveIssueAdmin(managed);
        assertThat(managed.getCode()).isEqualTo("NEW_CODE");
        assertThat(managed.getType()).isEqualTo(Issue.SYSTEM);
        assertThat(managed.getPriority()).isEqualTo("high");
        assertThat(managed.getSortOrderId()).isEqualTo(9);
    }

    @Test
    @DisplayName("should reject GET on ClinicManage2Action method=update with 405 and update only managed clinic on POST")
    void shouldEnforcePostAndManagedClinicUpdate_inClinicManage2Action() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "update");
        ClinicManage2Action getAction = new ClinicManage2Action();

        assertThat(getAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(clinicDAO);

        Clinic managed = new Clinic();
        managed.setId(1);
        managed.setClinicName("FAKE Original Clinic");
        managed.setStatus("A");
        when(clinicDAO.getClinic()).thenReturn(managed);

        request.setMethod("POST");
        request.setParameter("method", "update");
        request.setParameter("clinic.id", "9999");
        ClinicManage2Action postAction = new ClinicManage2Action();
        ClinicFormDto dto = new ClinicFormDto();
        dto.setClinicName("FAKE Updated Clinic");
        dto.setClinicCity("Hamilton");
        dto.setStatus("A");
        postAction.setClinic(dto);

        // An editor opened for a different clinic must not update the current row.
        assertThat(postAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(clinicDAO, never()).save(any());
        assertThat(managed.getClinicName()).isEqualTo("FAKE Original Clinic");

        response.reset();
        request.setParameter("clinic.id", "1");
        assertThat(postAction.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(clinicDAO).save(managed);
        assertThat(managed.getId()).isEqualTo(1);
        assertThat(managed.getClinicName()).isEqualTo("FAKE Updated Clinic");
        assertThat(managed.getClinicCity()).isEqualTo("Hamilton");

        // Deactivation status 'I' is also accepted
        dto.setStatus("I");
        postAction.setClinic(dto);
        assertThat(postAction.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(managed.getStatus()).isEqualTo("I");
    }

    @Test
    @DisplayName("should save the edited facility message under the ID supplied by the form")
    void shouldPreserveFacilityMessageId_whenPostingAnEdit() throws Exception {
        var message = new FacilityMessage();
        message.setId(10);
        message.setFacilityId(1);
        message.setMessage("Before editing");
        when(organizationMessageManager.getMessage("10")).thenReturn(message);
        when(organizationMessageManager.getMessagesByFacilityIdOrNull(1)).thenReturn(List.of(message));

        request.setMethod("GET");
        request.setParameter("method", "edit");
        request.setParameter("id", "10");
        var edit = new OrganizationMessage2Action();
        assertThat(edit.execute()).isEqualTo("edit");
        var form = edit.getFacility_message();
        assertThat(form.getId()).isEqualTo(10);
        assertThat(form.getMessage()).isEqualTo("Before editing");
        var jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/caisicore/FacilityMessageForm.jsp"));
        assertThat(jsp).contains("<s:set var=\"messageForm\" scope=\"page\" value=\"facility_message\"/>");
        var hiddenId = Jsoup.parse(jsp).selectFirst("form[name=facilityMessageForm] input[type=hidden][name=id]");
        assertThat(hiddenId).isNotNull();
        var el = new ELProcessor();
        el.defineBean("messageForm", form);
        el.defineFunction("carlos", "forHtmlAttribute", SafeEncode.class.getMethod("forHtmlAttribute", String.class));
        var context = el.getELManager().getELContext();
        String renderedId = ELManager.getExpressionFactory()
                .createValueExpression(context, hiddenId.attr("value"), String.class).getValue(context);
        assertThat(renderedId).isEqualTo("10");

        var post = new MockHttpServletRequest("POST", "/FacilityMessage");
        post.setSession(request.getSession(false));
        post.setParameter("method", "save");
        post.setParameter(hiddenId.attr("name"), renderedId);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(post);
        var save = new OrganizationMessage2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };
        var submitted = new FacilityMessageFormDto();
        submitted.setMessage("After editing");
        save.setFacility_message(submitted);

        assertThat(save.execute()).isEqualTo("list");
        verify(organizationMessageManager).saveFacilityMessage(org.mockito.ArgumentMatchers.same(message));
        assertThat(message.getId()).isEqualTo(10);
        assertThat(message.getMessage()).isEqualTo("After editing");
        assertThat((List<?>) post.getAttribute("ActiveFacilityMessages")).hasSize(1);
    }

    @Test
    @DisplayName("should cover OrganizationMessage2Action edit, save, program scope, expiry, and missing facility branches")
    void shouldCoverOrganizationMessageBranches_whenEditingAndSaving() {
        OrganizationMessage2Action action = new OrganizationMessage2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };

        // edit() with null id and blank id skips lookup
        request.setMethod("GET");
        request.setParameter("method", "edit");
        assertThat(action.execute()).isEqualTo("edit");
        request.setParameter("id", "   ");
        assertThat(action.execute()).isEqualTo("edit");

        // edit() with same-facility message populates DTO
        FacilityMessage sameMsg = new FacilityMessage();
        sameMsg.setId(10);
        sameMsg.setFacilityId(1);
        sameMsg.setMessage("Same clinic");
        when(organizationMessageManager.getMessage("10")).thenReturn(sameMsg);
        request.setParameter("id", "10");
        assertThat(action.execute()).isEqualTo("edit");
        assertThat(action.getFacility_message().getId()).isEqualTo(10);

        // save() with null DTO and non-numeric request id -> 400
        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("id", "abc");
        action.setFacility_message(null);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        // save() with id from request param updating existing same-facility message + DTO expiry fields + null managedFacility fallback
        response = new MockHttpServletResponse();
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("id", "10");
        FacilityMessageFormDto updateDto = new FacilityMessageFormDto();
        updateDto.setFacilityId(0);
        updateDto.setMessage("Updated msg");
        updateDto.setExpiry_hour("09");
        updateDto.setExpiry_minute("15");
        updateDto.setProgramId(0);
        action.setFacility_message(updateDto);
        when(facilityDao.find((Object) Integer.valueOf(1))).thenReturn(null);
        when(organizationMessageManager.getMessagesByFacilityIdOrNull(1)).thenReturn(List.of());
        assertThat(action.execute()).isEqualTo("list");

        // save() with targetId <= 0 creates new; explicitly cleared expiry fields reset stale values
        request.removeParameter("id");
        request.setParameter("facility_message.expiry_day", "");
        request.setParameter("facility_message.expiry_hour", "");
        request.setParameter("facility_message.expiry_minute", "");
        FacilityMessageFormDto zeroIdDto = new FacilityMessageFormDto();
        zeroIdDto.setId(0);
        zeroIdDto.setMessage("New msg");
        zeroIdDto.setExpiry_day("");
        zeroIdDto.setExpiry_hour("");
        zeroIdDto.setExpiry_minute("");
        action.setFacility_message(zeroIdDto);
        assertThat(action.execute()).isEqualTo("list");
        verify(organizationMessageManager, org.mockito.Mockito.atLeastOnce())
                .saveFacilityMessage(org.mockito.ArgumentMatchers.argThat(m -> m != null && "New msg".equals(m.getMessage())));
        request.removeParameter("facility_message.expiry_day");
        request.removeParameter("facility_message.expiry_hour");
        request.removeParameter("facility_message.expiry_minute");
        request.setParameter("expiry_hour", "");
        request.setParameter("expiry_minute", "");
        assertThat(action.execute()).isEqualTo("list");
        request.removeParameter("expiry_hour");
        request.removeParameter("expiry_minute");

        FacilityMessageFormDto missingIdDto = new FacilityMessageFormDto();
        missingIdDto.setId(404);
        when(organizationMessageManager.getMessage("404")).thenReturn(null);
        action.setFacility_message(missingIdDto);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("facility scope");

        // save() with programId outside current facility (null list and list with null/other program)
        FacilityMessageFormDto badProgramDto = new FacilityMessageFormDto();
        badProgramDto.setProgramId(99);
        action.setFacility_message(badProgramDto);
        when(programManager.getPrograms(1)).thenReturn(null);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Program is outside current facility scope");

        Program otherProg = new Program();
        otherProg.setId(88);
        when(programManager.getPrograms(1)).thenReturn(java.util.Arrays.asList(null, otherProg));
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Program is outside current facility scope");

        // Missing currentFacility context (null session and null currentFacility.id)
        Facility noIdFacility = new Facility("NoId", "");
        when(loggedInInfo.getCurrentFacility()).thenReturn(noIdFacility);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing current facility context");

        when(loggedInInfo.getCurrentFacility()).thenReturn(null);
        HttpServletRequest sessionlessReq = mock(HttpServletRequest.class);
        when(sessionlessReq.getMethod()).thenReturn("POST");
        when(sessionlessReq.getParameter("method")).thenReturn("save");
        when(sessionlessReq.getSession()).thenReturn(null);
        servletCtx.when(ServletActionContext::getRequest).thenReturn(sessionlessReq);
        OrganizationMessage2Action sessionlessAction = new OrganizationMessage2Action();
        assertThatThrownBy(sessionlessAction::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing current facility context");

        // view() with populated currentFacility covers non-null facility branch
        servletCtx.when(ServletActionContext::getRequest).thenReturn(request);
        when(loggedInInfo.getCurrentFacility()).thenReturn(facilityOne);
        when(facilityMessageDao.getMessagesByFacilityIdOrNullAndProgramIdOrNull(1, null)).thenReturn(List.of());
        assertThat(new OrganizationMessage2Action().view()).isEqualTo("view");
    }

    @Test
    @DisplayName("should cover IssueAdmin2Action edit, missing id, invalid id, duplicate code, and null DTO branches")
    void shouldCoverIssueAdminBranches_whenEditingAndSaving() {
        IssueAdmin2Action action = new IssueAdmin2Action() {
            @Override
            public String getText(String key) {
                return key;
            }
        };

        // edit() with found entity and missing entity
        Issue existing = new Issue();
        existing.setId(11L);
        existing.setCode("CODE_11");
        existing.setRole("doctor");
        when(issueAdminManager.getIssueAdmin("11")).thenReturn(existing);
        when(issueAdminManager.getIssueAdmin("999")).thenReturn(null);
        when(secRoleDao.findAll()).thenReturn(List.of());

        request.setMethod("GET");
        request.setParameter("method", "edit");
        request.setParameter("id", "11");
        assertThat(action.execute()).isEqualTo("edit");
        assertThat(action.getIssueAdmin().getCode()).isEqualTo("CODE_11");

        request.setParameter("id", "999");
        assertThat(action.execute()).isEqualTo("list");

        // save() with null DTO and non-numeric request id -> 400
        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("id", "bad");
        action.setIssueAdmin(null);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        // save() with valid request id not found -> list
        response = new MockHttpServletResponse();
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("id", "999");
        action.setIssueAdmin(null);
        assertThat(action.execute()).isEqualTo("list");

        // save() with id <= 0 and null issueAdmins / null code persists new issue
        request.removeParameter("id");
        IssueAdminFormDto zeroDto = new IssueAdminFormDto();
        zeroDto.setId(0L);
        zeroDto.setCode(null);
        zeroDto.setDescription("Created issue");
        action.setIssueAdmin(zeroDto);
        when(issueAdminManager.getIssueAdmins()).thenReturn(null);
        assertThat(action.execute()).isEqualTo("list");
        verify(issueAdminManager).saveIssueAdmin(org.mockito.ArgumentMatchers.argThat(i -> i != null && "Created issue".equals(i.getDescription())));

        // save() with id <= 0 and non-null issueAdmins + null code also succeeds (covers issueAdmins != null && newCode == null)
        when(issueAdminManager.getIssueAdmins()).thenReturn(List.of(existing));
        assertThat(action.execute()).isEqualTo("list");

        // save() updating existing issue with its own unchanged code succeeds (covers same-id match branch)
        IssueAdminFormDto sameCodeDto = new IssueAdminFormDto();
        sameCodeDto.setId(11L);
        sameCodeDto.setCode("CODE_11");
        sameCodeDto.setDescription("Updated self");
        action.setIssueAdmin(sameCodeDto);
        assertThat(action.execute()).isEqualTo("list");

        // save() duplicate code conflict -> returns "edit"
        Issue other = new Issue();
        other.setId(22L);
        other.setCode("DUP_CODE");
        when(issueAdminManager.getIssueAdmins()).thenReturn(List.of(existing, other));
        IssueAdminFormDto dupDto = new IssueAdminFormDto();
        dupDto.setId(11L);
        dupDto.setCode("DUP_CODE");
        action.setIssueAdmin(dupDto);
        assertThat(action.execute()).isEqualTo("edit");
    }

    @Test
    @DisplayName("should cover PMmodule and facility FacilityManager2Action create, id fallback, contact fields, missing, null DTO, and session refresh branches")
    void shouldCoverBothFacilityManagerActionBranches_forCreateMissingAndSessionRefresh() {
        // PMmodule FacilityManager2Action branches
        io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action pmAction =
                new io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action() {
                    @Override
                    public String getText(String key, String defaultValue) {
                        return key;
                    }
                };
        when(facilityDao.findAll(true)).thenReturn(List.of());
        when(facilityDao.find((Object) Integer.valueOf(404))).thenReturn(null);

        request.setMethod("GET");
        request.setParameter("id", "404");
        assertThat(pmAction.view()).isEqualTo("list");
        assertThat(pmAction.edit()).isEqualTo("list");
        assertThat(pmAction.delete()).isEqualTo("list");
        assertThat(pmAction.add()).isEqualTo("edit");

        // PMmodule save(): invalid request id fallback -> 400
        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("id", "bad-id");
        pmAction.setFacility(null);
        assertThat(pmAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        // PMmodule save(): blank request id fallback skips lookup and creates via persist
        response = new MockHttpServletResponse();
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("id", "   ");
        pmAction.setFacility(null);
        org.mockito.Mockito.doAnswer(inv -> {
            Facility f = inv.getArgument(0);
            f.setId(100);
            return null;
        }).when(facilityDao).persist(any(Facility.class));
        assertThat(pmAction.execute()).isEqualTo("list");

        // PMmodule save(): valid request id fallback when dto.id is null -> updates existing facility
        response = new MockHttpServletResponse();
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        Facility pmExisting = new Facility("PM Existing", "Old");
        pmExisting.setId(7);
        when(facilityDao.find((Object) Integer.valueOf(7))).thenReturn(pmExisting);
        request.setParameter("id", "7");
        FacilityFormDto pmFallbackDto = new FacilityFormDto();
        pmFallbackDto.setName("PM Updated");
        pmAction.setFacility(pmFallbackDto);
        when(loggedInInfo.getCurrentFacility()).thenReturn(null);
        assertThat(pmAction.execute()).isEqualTo("list");
        verify(facilityDao).merge(pmExisting);
        assertThat(pmExisting.getName()).isEqualTo("PM Updated");

        // PMmodule save(): null dto (create new with persist), missing targetId -> list, id=0 -> persist
        request.removeParameter("id");
        pmAction.setFacility(null);
        assertThat(pmAction.execute()).isEqualTo("list");
        verify(facilityDao, org.mockito.Mockito.times(2)).persist(any(Facility.class));

        FacilityFormDto missingDto = new FacilityFormDto();
        missingDto.setId(404);
        pmAction.setFacility(missingDto);
        assertThat(pmAction.execute()).isEqualTo("list");

        FacilityFormDto zeroDto = new FacilityFormDto();
        zeroDto.setId(0);
        zeroDto.setRegistrationIntake(-1);
        pmAction.setFacility(zeroDto);
        Facility noIdCurrent = new Facility("NoId", "");
        when(loggedInInfo.getCurrentFacility()).thenReturn(noIdCurrent);
        assertThat(pmAction.execute()).isEqualTo("list");
        verify(facilityDao, org.mockito.Mockito.times(3)).persist(any(Facility.class));

        zeroDto.setRegistrationIntake(7);
        pmAction.setFacility(zeroDto);
        assertThat(pmAction.execute()).isEqualTo("list");

        // io.github.carlos_emr.carlos.facility.FacilityManager2Action branches
        io.github.carlos_emr.carlos.facility.FacilityManager2Action facAction =
                new io.github.carlos_emr.carlos.facility.FacilityManager2Action() {
                    @Override
                    public String getText(String key, String defaultValue) {
                        return key;
                    }
                };
        request.setMethod("GET");
        request.setParameter("id", "404");
        assertThat(facAction.edit()).isEqualTo("list");
        assertThat(facAction.delete()).isEqualTo("list");

        // facility save(): invalid request id fallback -> 400
        request.setMethod("POST");
        request.setParameter("method", "save");
        request.setParameter("id", "bad-id");
        facAction.setFacility(null);
        assertThat(facAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        // facility save(): blank request id fallback skips lookup and creates via persist
        response = new MockHttpServletResponse();
        servletCtx.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("id", "   ");
        facAction.setFacility(null);
        when(loggedInInfo.getCurrentFacility()).thenReturn(null);
        assertThat(facAction.execute()).isEqualTo("list");
        verify(facilityDao, org.mockito.Mockito.times(5)).persist(any(Facility.class));

        // facility save(): null dto without id creates via persist
        request.removeParameter("id");
        facAction.setFacility(null);
        assertThat(facAction.execute()).isEqualTo("list");
        verify(facilityDao, org.mockito.Mockito.times(6)).persist(any(Facility.class));

        FacilityFormDto facZero = new FacilityFormDto();
        facZero.setId(0);
        facAction.setFacility(facZero);
        when(loggedInInfo.getCurrentFacility()).thenReturn(noIdCurrent);
        assertThat(facAction.execute()).isEqualTo("list");
        verify(facilityDao, org.mockito.Mockito.times(7)).persist(any(Facility.class));

        FacilityFormDto facMissing = new FacilityFormDto();
        facMissing.setId(404);
        facAction.setFacility(facMissing);
        assertThat(facAction.execute()).isEqualTo("list");

        // facility save(): request id fallback + optional contact fields preserved/updated + session refresh
        Facility existingFac = new Facility("Existing", "Desc");
        existingFac.setId(1);
        when(facilityDao.find((Object) Integer.valueOf(1))).thenReturn(existingFac);
        when(loggedInInfo.getCurrentFacility()).thenReturn(facilityOne);
        request.setParameter("id", "1");
        FacilityFormDto facUpdate = new FacilityFormDto();
        facUpdate.setName("Refreshed");
        facUpdate.setContactName("Dr. FAKE");
        facUpdate.setContactEmail("fake@example.invalid");
        request.setParameter("facility.contactPhone", "604-555-0100");
        facUpdate.setContactPhone(request.getParameter("facility.contactPhone"));
        facAction.setFacility(facUpdate);
        assertThat(facAction.execute()).isEqualTo("list");
        verify(facilityDao).merge(existingFac);
        assertThat(existingFac.getContactName()).isEqualTo("Dr. FAKE");
        assertThat(existingFac.getContactEmail()).isEqualTo("fake@example.invalid");
        assertThat(existingFac.getContactPhone()).isEqualTo("604-555-0100");
        assertThat(request.getSession().getAttribute("currentFacility")).isSameAs(existingFac);
    }
}
