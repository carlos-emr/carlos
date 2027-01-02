/*
 * SPDX-FileCopyrightText: 2027 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the tickler page view-model assemblers.
 *
 * @since 2027-01-01
 */
@DisplayName("Tickler view-model assemblers")
@Tag("unit")
@Tag("tickler")
class TicklerViewModelAssemblersUnitTest {

    private static LoggedInInfo user(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = new Provider(providerNo);
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        provider.setStatus("1");
        info.setLoggedInProvider(provider);
        return info;
    }

    @Test
    void shouldMapViewableAndRestrictedAttachments_forSharedPanel() {
        TicklerAttachmentData viewableLab = new TicklerAttachmentData(DocumentType.LAB, "12", "MDS", "FAKE Lab", true);
        TicklerAttachmentData restrictedDoc = new TicklerAttachmentData(DocumentType.DOC, "99", null, null, false);

        TicklerAttachmentsViewModel model = TicklerAttachmentsViewModel.of(
                user("999998"), "42", List.of(viewableLab, restrictedDoc), Locale.ENGLISH, "/carlos");

        assertThat(model.currentProviderNo()).isEqualTo("999998");
        assertThat(model.demographicNo()).isEqualTo("42");
        assertThat(model.attachmentCount()).isEqualTo(2);
        assertThat(model.viewableItems()).singleElement().satisfies(item -> {
            assertThat(item.paramName()).isEqualTo("labNo");
            assertThat(item.renderedParamName()).isEqualTo("renderedLabNo");
            assertThat(item.submissionValue()).isEqualTo("MDS:12");
            assertThat(item.pickerElementId()).isEqualTo("labNoMDS12");
            assertThat(item.delegateId()).isEqualTo("delegate_labNoMDS12");
        });
        assertThat(model.dialogSettings().chooseUrl()).isEqualTo("/carlos/chooseTicklerAttachments?demographicNo=");
    }

    @Test
    void shouldBuildTruncatedStaleSelectionNoticeAndClearSession_whenRefusedTicklersPresent() {
        TicklerManager ticklerManager = mock(TicklerManager.class);
        Tickler tickler = new Tickler();
        tickler.setId(55);
        tickler.setStatus(Tickler.STATUS.D);
        tickler.setMessage("x".repeat(130));
        when(ticklerManager.getTickler(any(), org.mockito.ArgumentMatchers.eq(55))).thenReturn(tickler);
        when(ticklerManager.getTickler(any(), org.mockito.ArgumentMatchers.eq(56))).thenReturn(null);

        MockHttpSession session = new MockHttpSession();
        TicklerRenderedStatus.rememberRefused(session, List.of(55, 56));
        StaleTicklerSelectionViewModelAssembler assembler = new StaleTicklerSelectionViewModelAssembler(ticklerManager);

        StaleTicklerSelectionViewModel model = assembler.assemble(session, user("999998"));

        assertThat(model.parameterName()).isEqualTo(TicklerRenderedStatus.PARAMETER);
        assertThat(model.items()).singleElement().satisfies(item -> {
            assertThat(item.ticklerNo()).isEqualTo(55);
            assertThat(item.message()).hasSize(121).endsWith("\u2026");
            assertThat(item.statusKey()).isEqualTo("tickler.ticklerMain.stDeleted");
        });
        assertThat(TicklerRenderedStatus.takeRefused(session)).isEmpty();
    }

    @Test
    void shouldAssembleActiveAndInactiveSuggestedTexts_forEditorWindow() {
        TicklerTextSuggestDao dao = mock(TicklerTextSuggestDao.class);
        TicklerTextSuggest active = new TicklerTextSuggest();
        active.setId(1);
        active.setSuggestedText("FAKE follow up");
        TicklerTextSuggest inactive = new TicklerTextSuggest();
        inactive.setId(2);
        inactive.setSuggestedText("FAKE archived");
        when(dao.getActiveTicklerTextSuggests()).thenReturn(List.of(active));
        when(dao.getInactiveTicklerTextSuggests()).thenReturn(List.of(inactive));

        TicklerSuggestedTextViewModel model = new TicklerSuggestedTextViewModelAssembler(dao).assemble(Locale.ENGLISH);

        assertThat(model.activeTexts()).containsExactly(new TicklerSuggestedTextViewModel.Option("1", "FAKE follow up"));
        assertThat(model.inactiveTexts()).containsExactly(new TicklerSuggestedTextViewModel.Option("2", "FAKE archived"));
        assertThat(model.settings().emptyText()).isNotBlank();
    }

    @Test
    void shouldClearPatientAndNormalizeDraftFields_whenDocumentPatientDropped() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
        SiteDao siteDao = mock(SiteDao.class);
        TicklerTextSuggestDao suggestDao = mock(TicklerTextSuggestDao.class);
        Provider provider = new Provider("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Doctor");
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));
        when(suggestDao.getActiveTicklerTextSuggests()).thenReturn(List.of());

        TicklerAddViewModelAssembler assembler = new TicklerAddViewModelAssembler(
                demographicDao, providerDao, userPropertyDao, siteDao, suggestDao);
        TicklerAddViewModelAssembler.Params params = new TicklerAddViewModelAssembler.Params(
                "false", "FAKE Name", "123", "panel", "true", "missing-provider",
                "Low", "HIGH", "2026-01-01", "2026-05-06", "FAKE draft", "", "DOC", "7");

        TicklerAddViewModel model = assembler.assemble(user("999998"), true, "42", params, Locale.ENGLISH, "/carlos");

        assertThat(model.patientDroppedForDocument()).isTrue();
        assertThat(model.requestDemographicNo()).isEmpty();
        assertThat(model.demoNoValue()).isEmpty();
        assertThat(model.priority()).isEqualTo("High");
        assertThat(model.xmlAppointmentDate()).isEqualTo("2026-05-06");
        assertThat(model.unavailableTaskAssignee()).isTrue();
        assertThat(model.taskTo()).isEmpty();
        assertThat(model.settings().broadcastDemoNo()).isEqualTo("0");
        verifyNoInteractions(demographicDao);
    }

    @Test
    void shouldKeepInactiveAssigneeAndMissingCreator_whenAssemblingEditModel() {
        DemographicManager demographics = mock(DemographicManager.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        TicklerTextSuggestDao suggestDao = mock(TicklerTextSuggestDao.class);
        TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);

        Demographic patient = new Demographic(42, "FAKE", "Patient");
        when(demographics.getDemographicWithExt(any(), org.mockito.ArgumentMatchers.eq(42))).thenReturn(patient);
        Provider active = new Provider("100");
        active.setFirstName("Active");
        active.setLastName("One");
        active.setStatus("1");
        Provider inactive = new Provider("200");
        inactive.setFirstName("Former");
        inactive.setLastName("Two");
        inactive.setStatus("0");
        when(providerDao.getActiveProviders()).thenReturn(List.of(active));
        when(providerDao.getProvider("200")).thenReturn(inactive);
        when(providerDao.getProvider("ghost")).thenReturn(null);
        when(suggestDao.getActiveTicklerTextSuggests()).thenReturn(List.of());
        when(attachments.listAttachments(any(), any(Tickler.class))).thenReturn(List.of());

        Tickler tickler = new Tickler();
        tickler.setId(7);
        tickler.setDemographicNo(42);
        tickler.setCreator("ghost");
        tickler.setTaskAssignedTo("200");
        tickler.setStatus(Tickler.STATUS.C);
        tickler.setPriority(Tickler.PRIORITY.High);
        tickler.setCreateDate(new Date(1000));
        tickler.setServiceDate(new Date(2000));
        TicklerComment orphanComment = new TicklerComment();
        orphanComment.setMessage("FAKE orphan comment");
        orphanComment.setUpdateDate(new Date(3000));
        tickler.setComments(new LinkedHashSet<>(Set.of(orphanComment)));

        TicklerEditViewModel model = new TicklerEditViewModelAssembler(demographics, providerDao, suggestDao, attachments)
                .assemble(user("999998"), tickler, "nav", Locale.ENGLISH, "/carlos");

        assertThat(model.creatorName()).isEqualTo("ghost");
        assertThat(model.statusCode()).isEqualTo("C");
        assertThat(model.priorityName()).isEqualTo("High");
        assertThat(model.assignees()).hasSize(2);
        assertThat(model.assignees().getFirst())
                .isEqualTo(new TicklerEditViewModel.AssigneeOption("200", "Two, Former", true, true));
        assertThat(model.comments()).singleElement().satisfies(comment -> {
            assertThat(comment.authorName()).isEmpty();
            assertThat(comment.message()).isEqualTo("FAKE orphan comment");
        });
    }

    @Test
    void shouldQueryNothingAndOmitAddUrl_whenDemoMainHasNoAuthorizedPatient() {
        TicklerManager ticklerManager = mock(TicklerManager.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demographicDao = mock(DemographicDao.class);
        TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
        when(attachments.listAttachments(any(), org.mockito.ArgumentMatchers.anyList())).thenReturn(Map.of());

        TicklerDemoMainViewModelAssembler assembler = new TicklerDemoMainViewModelAssembler(
                ticklerManager, providerDao, demographicDao, attachments,
                new StaleTicklerSelectionViewModelAssembler(ticklerManager));
        TicklerDemoMainViewModelAssembler.Params params = new TicklerDemoMainViewModelAssembler.Params(
                "0", "D", null, null, null, null);

        TicklerDemoMainViewModel model = assembler.assemble(
                user("999998"), null, params, null, null, Locale.ENGLISH, "/carlos");

        assertThat(model.rows()).isEmpty();
        assertThat(model.addTicklerUrl()).isNull();
        assertThat(model.showActionButtons()).isFalse();
        verifyNoInteractions(ticklerManager, demographicDao);
    }

    @Test
    void shouldApplySavedViewAndAllowlistFlatpickrLocale_inTicklerMainModel() {
        ViewDao viewDao = mock(ViewDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);
        SiteDao siteDao = mock(SiteDao.class);
        TicklerManager ticklerManager = mock(TicklerManager.class);

        View savedStatus = new View();
        savedStatus.setValue("C");
        View savedProvider = new View();
        savedProvider.setValue("111");
        when(viewDao.getView("tickler", "doctor", "999998"))
                .thenReturn(Map.of("ticklerview", savedStatus, "providerview", savedProvider));
        when(providerDao.getActiveProviders()).thenReturn(List.of());

        TicklerMainViewModelAssembler assembler = new TicklerMainViewModelAssembler(
                viewDao, providerDao, siteDao, new StaleTicklerSelectionViewModelAssembler(ticklerManager));
        TicklerMainViewModelAssembler.Params params = new TicklerMainViewModelAssembler.Params(
                null, "0", "1", "222", null, null, "A", "2026-01-01", "2026-02-01", "panel", null);

        TicklerMainViewModel model = assembler.assemble(
                user("999998"), "doctor", params, null, Locale.GERMAN, "/carlos");

        assertThat(model.hasDemoView()).isFalse();
        assertThat(model.showScheduleNav()).isTrue();
        assertThat(model.ticklerView()).isEqualTo("C");
        assertThat(model.providerView()).isEqualTo("111");
        assertThat(model.flatpickrLocale()).isEqualTo("en");
        assertThat(model.settings().refreshChannelScope()).isEqualTo("all");
    }
}
