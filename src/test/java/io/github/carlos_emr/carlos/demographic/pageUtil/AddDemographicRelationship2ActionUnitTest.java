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

import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.UUID;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AddDemographicRelationship2Action}'s GET/POST mutation gate.
 *
 * <p>The "Add Relation" popup (edit-view.jsp) opens this action with a plain GET carrying only
 * {@code demo} to render the contact-search form. {@code linkingDemo}/{@code relation} are only
 * present once the form is actually submitted. The action must render on the parameter-less GET
 * without persisting anything, must reject a GET that carries save data (linkingDemo + relation)
 * with 405, must not treat blank linkingDemo/relation as save data, and must persist only on a
 * genuine POST save. See issue #3352.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("AddDemographicRelationship2Action GET/POST mutation gate")
class AddDemographicRelationship2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private RelationshipsDao relationshipsDao;
    @Mock private CtlRelationshipsDao ctlRelationshipsDao;
    @Mock private DemographicDao demographicDao;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(RelationshipsDao.class, relationshipsDao);
        registerMock(CtlRelationshipsDao.class, ctlRelationshipsDao);
        registerMock(DemographicDao.class, demographicDao);
        when(demographicDao.lockForMerge(1373)).thenReturn(true);
        when(demographicDao.lockForMerge(1374)).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.isAllowedAccessToPatientRecord(eq(mockLoggedInInfo), anyInt()))
                .thenReturn(true);

        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_demographic"), eq("w"), nullable(String.class)))
                .thenReturn(true);
    }

    private AddDemographicRelationship2Action action() {
        return new AddDemographicRelationship2Action(securityInfoManager,
                new DemographicRelationshipService(securityInfoManager, demographicDao, relationshipsDao, ctlRelationshipsDao));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mocks != null) mocks.close();
    }

    @Test
    @DisplayName("should render contact-search form and never persist when GET has no mutation params")
    void shouldRenderContactSearchForm_whenGetWithoutMutationParams() throws Exception {
        request.setMethod("GET");
        request.setParameter("demo", "1373");
        request.setParameter("origDemo", "1373");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should render the popup for its actual demo-only opening request without persisting")
    void shouldRenderPopup_whenRequestOnlyCarriesDemo(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("demo", "1373");

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldLeaveTheFormUnbound_whenOpenedWithoutAChart() throws Exception {
        request.setMethod("GET");

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldBindTheOriginalChart_whenAContactIsSelectedFromSearch() throws Exception {
        request.setMethod("POST");
        request.setParameter("remarks", "1373");
        request.setParameter("demographic_no", "1374");

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verify(securityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 1373);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"demo", "remarks", "origDemo"})
    void shouldRefuseTheContactForm_whenTheSelectedChartIsRestricted(String parameter) {
        request.setMethod("GET");
        request.setParameter(parameter, "1373");
        when(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 1373)).thenReturn(false);

        assertThatThrownBy(() -> action().execute()).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    @DisplayName("should reject GET carrying linkingDemo+relation mutation intent with 405 and never persist")
    void shouldReject405_whenGetCarriesLinkingDemoAndRelationMutationIntent() throws Exception {
        request.setMethod("GET");
        // A GET carrying save data is the CSRF-via-GET attempt the gate must stop.
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");

        String result = action().execute();

        // Rejected with 405 before any persist — the method gate runs ahead of the DAO calls.
        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    // Blank (present-but-empty) values must not count as mutation intent: fromIntString("")
    // coerces to 0 the same as fromIntString(null), so this is the same garbage-row risk the
    // null-value gate exists to stop. The AND (not OR) semantics of the gate are guarded by
    // covering both-blank and each single-field-blank case.
    @ParameterizedTest(name = "should never persist when POST carries linkingDemo=\"{0}\" relation=\"{1}\"")
    @MethodSource("blankMutationParams")
    void shouldNotPersist_whenPostCarriesBlankMutationParam(String linkingDemo, String relation) throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", linkingDemo);
        request.setParameter("relation", relation);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    private static Stream<Arguments> blankMutationParams() {
        return Stream.of(
                Arguments.of("   ", ""),      // blank linkingDemo and relation
                Arguments.of("   ", "Spouse"), // blank linkingDemo only
                Arguments.of("1374", ""));     // blank relation only
    }

    @Test
    @DisplayName("should reject POST with missing origDemo with 400 and never persist")
    void shouldReject400_whenPostHasMissingOrigDemo() throws Exception {
        request.setMethod("POST");
        // origDemo intentionally omitted — fromIntString(null) would coerce to demographic 0.
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.getSession().setAttribute("user", "999998");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should reject POST with non-numeric linkingDemo with 400 and never persist")
    void shouldReject400_whenPostHasNonNumericLinkingDemo() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        // Non-blank but non-numeric — fromIntString("abc") would also coerce to demographic 0.
        request.setParameter("linkingDemo", "abc");
        request.setParameter("relation", "Spouse");
        request.getSession().setAttribute("user", "999998");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should reject POST with linkingDemo outside the int range with 400 and never persist")
    void shouldReject400_whenPostHasLinkingDemoOutsideIntRange() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        // Digit-only but overflows int — fromIntString would still coerce this to demographic 0
        // via its caught NumberFormatException, so the digit-only regex alone isn't enough.
        request.setParameter("linkingDemo", "2147483648");
        request.setParameter("relation", "Spouse");
        request.getSession().setAttribute("user", "999998");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should reject POST with linkingDemo=0 with 400 and never persist")
    void shouldReject400_whenPostHasZeroLinkingDemo() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        // "0" is digit-only and parses as a valid int, but demographic_no is an auto-increment
        // PK starting at 1 -- 0 is the exact placeholder fromIntString(null/blank) coerces to.
        request.setParameter("linkingDemo", "0");
        request.setParameter("relation", "Spouse");
        request.getSession().setAttribute("user", "999998");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should return success and never persist when GET carries the retired pmmClient Finished param")
    void shouldReturnSuccess_whenGetCarriesFinishedParam() throws Exception {
        request.setMethod("GET");
        request.setParameter("origDemo", "1373");
        request.setParameter("pmmClient", "Finished");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should reject GET carrying pmmClient=Finished with mutation intent with 405, not pmmClient")
    void shouldReject405_whenGetCarriesPmmClientFinishedWithMutationIntent() throws Exception {
        // The method gate must run before the pmmClient short-circuit, or pmmClient=Finished
        // could be used to slip a non-POST save attempt past the 405 check.
        request.setMethod("GET");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.setParameter("pmmClient", "Finished");

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(relationshipsDao);
        verifyNoInteractions(ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should persist the relationship when POST carries linkingDemo and relation")
    void shouldPersistRelationship_whenPostCarriesLinkingDemoAndRelation() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("demo", "1375");
        request.setParameter("remarks", "1376");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.getSession().setAttribute("user", "999998");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        // No configured inverse relation: the inverse-linking branch is skipped cleanly.
        when(ctlRelationshipsDao.findByValue("Spouse")).thenReturn(null);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        var saved = ArgumentCaptor.forClass(Relationships.class);
        verify(relationshipsDao).persist(saved.capture());
        assertThat(saved.getValue().getSubDecisionMaker()).isEqualTo("1");
        assertThat(saved.getValue().getEmergencyContact()).isEqualTo("1");
        assertThat(saved.getValue().getReciprocalToken()).isEqualTo(Relationships.UNPAIRED_TOKEN);
    }

    @Test
    void shouldReportTheMissingChart_whenTheSelectedContactNoLongerExists() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Partner");
        when(demographicDao.lockForMerge(1374)).thenReturn(false);

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @Test
    void shouldReturnTheExistingRelationship_whenTheSameContactIsSubmittedAgain() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Partner");
        request.setParameter("sdm", "yes");
        var existing = new Relationships();
        existing.setId(27);
        existing.setDemographicNo(1373);
        existing.setRelationDemographicNo(1374);
        existing.setRelation("Partner");
        existing.setSubDecisionMaker("1");
        when(relationshipsDao.findByDemographicNumber(1373)).thenReturn(List.of(existing));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        request.removeParameter("sdm");
        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.demographicRelationshipConflict");
        verify(relationshipsDao, never()).persist(any());
    }

    @Test
    void shouldReportAnIncompletePair_whenAnExactRetryFindsOnlyTheForwardRelationship() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Parent");
        var parent = new CtlRelationships();
        parent.setMaleInverse("Son");
        when(ctlRelationshipsDao.findByValue("Parent")).thenReturn(parent);
        var patient = new Demographic();
        patient.setSex("M");
        when(demographicDao.getDemographicById(1373)).thenReturn(patient);
        var existing = new Relationships();
        existing.setId(27);
        existing.setDemographicNo(1373);
        existing.setRelationDemographicNo(1374);
        existing.setRelation("Parent");
        when(relationshipsDao.findByDemographicNumber(1373)).thenReturn(List.of(existing));

        assertThat(action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.demographicRelationshipConflict");
        verify(relationshipsDao, never()).persist(any());
    }

    @Test
    void shouldAcknowledgeTheExistingPair_whenTheConfiguredInverseChangedAfterASexCorrection() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Parent");
        var parent = new CtlRelationships();
        parent.setMaleInverse("Son");
        parent.setFemaleInverse("Daughter");
        when(ctlRelationshipsDao.findByValue("Parent")).thenReturn(parent);
        var correctedPatient = new Demographic();
        correctedPatient.setSex("F");
        when(demographicDao.getDemographicById(1373)).thenReturn(correctedPatient);
        var existing = new Relationships();
        existing.setId(27);
        existing.setDemographicNo(1373);
        existing.setRelationDemographicNo(1374);
        existing.setRelation("Parent");
        existing.setReciprocalToken(UUID.randomUUID().toString());
        var inverse = new Relationships();
        inverse.setId(28);
        inverse.setDemographicNo(1374);
        inverse.setRelationDemographicNo(1373);
        inverse.setRelation("Son");
        inverse.setReciprocalToken(existing.getReciprocalToken());
        when(relationshipsDao.findByDemographicNumber(1373)).thenReturn(List.of(existing));
        when(relationshipsDao.findByDemographicNumber(1374)).thenReturn(List.of(inverse));

        assertThat(action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(relationshipsDao, never()).persist(any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1373, 1374})
    void shouldRefuseEmergencyAndDecisionMakerChanges_whenEitherPatientIsRestricted(int restricted) {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        when(securityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, restricted)).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> action().execute())
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @Test
    @DisplayName("should persist a flipped inverse row when the relation has a sex-specific inverse")
    void shouldPersistInverseRelationship_whenRelationHasMaleInverseAndOrigDemoIsMale() throws Exception {
        request.setMethod("POST");
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        request.setParameter("relation", "Parent");
        request.getSession().setAttribute("user", "999998");

        CtlRelationships parentRelation = new CtlRelationships();
        parentRelation.setValue("Parent");
        parentRelation.setMaleInverse("Son");
        parentRelation.setFemaleInverse("Daughter");
        when(ctlRelationshipsDao.findByValue("Parent")).thenReturn(parentRelation);

        Demographic origDemographic = new Demographic();
        origDemographic.setSex("M");
        when(demographicDao.getDemographicById(1373)).thenReturn(origDemographic);

        String result = action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);

        ArgumentCaptor<Relationships> captor = ArgumentCaptor.forClass(Relationships.class);
        verify(relationshipsDao, times(2)).persist(captor.capture());
        List<Relationships> persisted = captor.getAllValues();

        // Forward row: origDemo -> linkingDemo, the relation as submitted.
        assertThat(persisted.get(0).getDemographicNo()).isEqualTo(1373);
        assertThat(persisted.get(0).getRelationDemographicNo()).isEqualTo(1374);
        assertThat(persisted.get(0).getRelation()).isEqualTo("Parent");

        // Inverse row: flipped linkingDemo -> origDemo, using the male inverse since origDemo's
        // sex is "M" (inverseRelation resolves the inverse relative to the ORIGINAL
        // demographic's sex before flipping which side each demographic is on).
        assertThat(persisted.get(1).getDemographicNo()).isEqualTo(1374);
        assertThat(persisted.get(1).getRelationDemographicNo()).isEqualTo(1373);
        assertThat(persisted.get(1).getRelation()).isEqualTo("Son");
        assertThat(persisted.get(0).getSubDecisionMaker()).isEqualTo("1");
        assertThat(persisted.get(0).getEmergencyContact()).isEqualTo("1");
        assertThat(persisted.get(1).getSubDecisionMaker()).isEqualTo("0");
        assertThat(persisted.get(1).getEmergencyContact()).isEqualTo("0");
        assertThat(persisted.get(0).getReciprocalToken()).matches("[0-9a-f-]{36}")
                .isEqualTo(persisted.get(1).getReciprocalToken());
    }
}
