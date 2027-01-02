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

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.RelationshipsDao;
import io.github.carlos_emr.carlos.commn.model.CtlRelationships;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Relationships;
import io.github.carlos_emr.carlos.demographic.service.DemographicRelationshipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The page with the relations of a patient, and a new relation. Opening the page and picking the other person store
 * nothing; only the POST of the form does (issue #3352).
 */
@Tag("unit")
@Tag("security")
class DemographicRelationshipControllerUnitTest {

    private static final String SHOW = "/demographic/AddRelation";
    private static final String SAVE = "/demographic/AddRelationSave";
    private static final String PAGE = "/WEB-INF/jsp/demographic/AddAlternateContact.jsp";
    private static final String NO_RIGHT_PAGE = "/WEB-INF/jsp/error/securityError.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RelationshipsDao relationshipsDao = mock(RelationshipsDao.class);
    private final CtlRelationshipsDao ctlRelationshipsDao = mock(CtlRelationshipsDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final DemographicRelationshipController controller = new DemographicRelationshipController(rights,
            new DemographicRelationshipService(rights, demographicDao, relationshipsDao, ctlRelationshipsDao),
            mock(AddAlternateContactViewModelAssembler.class));
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(demographicDao.lockForMerge(1373)).thenReturn(true);
        when(demographicDao.lockForMerge(1374)).thenReturn(true);
        pages = PageServletFixture.with(rights, DemographicRelationshipController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** The page of the answer, null if there is none. */
    private String send() throws Exception {
        response = pages.send(request);
        return response.getForwardedUrl();
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "save", "delete"})
    void shouldNeedTheRightToWrite_forEveryOperation(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_demographic");
    }

    @Test
    void shouldRefuseTheSave_onTheAddressOfThePage() throws Exception {
        request = pages.signedIn("POST", SHOW);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "2147483648"})
    void shouldRefuseThePage_forANumberThatIsNoPatient(String patient) throws Exception {
        request = pages.signedIn("GET", SHOW);
        request.setParameter("demo", patient);

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldRenderContactSearchForm_whenGetWithoutMutationParams() throws Exception {
        request = pages.signedIn("GET", SHOW);
        request.setParameter("demo", "1373");
        request.setParameter("origDemo", "1373");

        assertThat(send()).isEqualTo(PAGE);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderPopup_whenRequestOnlyCarriesDemo(String method) throws Exception {
        request = pages.signedIn(method, SHOW);
        request.setParameter("demo", "1373");

        assertThat(send()).isEqualTo(PAGE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldLeaveTheFormUnbound_whenOpenedWithoutAChart() throws Exception {
        request = pages.signedIn("GET", SHOW);

        assertThat(send()).isEqualTo(PAGE);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldBindTheOriginalChart_whenAContactIsSelectedFromSearch() throws Exception {
        request = pages.signedIn("POST", SHOW);
        request.setParameter("remarks", "1373");
        request.setParameter("demographic_no", "1374");

        assertThat(send()).isEqualTo(PAGE);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(1373));
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"demo", "remarks", "origDemo"})
    void shouldRefuseTheContactForm_whenTheSelectedChartIsRestricted(String parameter) throws Exception {
        request = pages.signedIn("GET", SHOW);
        request.setParameter(parameter, "1373");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(1373))).thenReturn(false);

        assertThat(send()).isEqualTo(NO_RIGHT_PAGE);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldReturnSuccess_whenGetCarriesFinishedParam() throws Exception {
        request = pages.signedIn("GET", SHOW);
        request.setParameter("origDemo", "1373");
        request.setParameter("pmmClient", "Finished");

        assertThat(send()).isEqualTo(PAGE);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseTheSave_forGetAndHead(String method) throws Exception {
        request = pages.signedIn(method, SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    /** Without a second patient or a kind of relation there is nothing to store. */
    @ParameterizedTest
    @MethodSource("blankMutationParams")
    void shouldNotPersist_whenPostCarriesBlankMutationParam(String linkingDemo, String relation) throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", linkingDemo);
        request.setParameter("relation", relation);

        assertThat(send()).isEqualTo(PAGE);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    private static Stream<Arguments> blankMutationParams() {
        return Stream.of(
                Arguments.of("", ""),
                Arguments.of("", "Spouse"),
                Arguments.of("   ", "Spouse"),
                Arguments.of("1374", ""),
                Arguments.of("1374", "   "));
    }

    @Test
    void shouldRefuseTheSave_withoutThePatientOfThePage() throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    /** Digits alone are not enough: a number that is too large is no patient either. */
    @ParameterizedTest
    @CsvSource({"1373,abc", "1373,2147483648", "1373,0", "1373,-1", "0,1374", "abc,1374"})
    void shouldRefuseTheSave_forANumberThatIsNoPatient(String patient, String other) throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", patient);
        request.setParameter("linkingDemo", other);
        request.setParameter("relation", "Spouse");

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao, demographicDao);
    }

    @Test
    void shouldPersistRelationship_whenPostCarriesLinkingDemoAndRelation() throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("demo", "1375");
        request.setParameter("remarks", "1376");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        // No configured inverse relation: the inverse-linking branch is skipped cleanly.
        when(ctlRelationshipsDao.findByValue("Spouse")).thenReturn(null);

        assertThat(send()).isEqualTo(PAGE);
        assertThat(request.getAttribute("demo")).isEqualTo("1373");
        var saved = ArgumentCaptor.forClass(Relationships.class);
        verify(relationshipsDao).persist(saved.capture());
        assertThat(saved.getValue().getSubDecisionMaker()).isEqualTo("1");
        assertThat(saved.getValue().getEmergencyContact()).isEqualTo("1");
        assertThat(saved.getValue().getReciprocalToken()).isEqualTo(Relationships.UNPAIRED_TOKEN);
    }

    @Test
    void shouldReportTheMissingChart_whenTheSelectedContactNoLongerExists() throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Partner");
        when(demographicDao.lockForMerge(1374)).thenReturn(false);

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(request.getAttribute("demo")).isNull();
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @Test
    void shouldReturnTheExistingRelationship_whenTheSameContactIsSubmittedAgain() throws Exception {
        request = pages.signedIn("POST", SAVE);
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

        assertThat(send()).isEqualTo(PAGE);
        request.removeParameter("sdm");
        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.demographicRelationshipConflict");
        verify(relationshipsDao, never()).persist(any());
    }

    @Test
    void shouldReportAnIncompletePair_whenAnExactRetryFindsOnlyTheForwardRelationship() throws Exception {
        request = pages.signedIn("POST", SAVE);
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

        assertThat(send()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.demographicRelationshipConflict");
        verify(relationshipsDao, never()).persist(any());
    }

    @Test
    void shouldAcknowledgeTheExistingPair_whenTheConfiguredInverseChangedAfterASexCorrection() throws Exception {
        request = pages.signedIn("POST", SAVE);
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

        assertThat(send()).isEqualTo(PAGE);
        verify(relationshipsDao, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1373, 1374})
    void shouldRefuseEmergencyAndDecisionMakerChanges_whenEitherPatientIsRestricted(int restricted) throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("relation", "Spouse");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(restricted))).thenReturn(false);
        assertThat(send()).isEqualTo(NO_RIGHT_PAGE);
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(relationshipsDao, ctlRelationshipsDao);
    }

    @Test
    void shouldPersistInverseRelationship_whenRelationHasMaleInverseAndOrigDemoIsMale() throws Exception {
        request = pages.signedIn("POST", SAVE);
        request.setParameter("origDemo", "1373");
        request.setParameter("linkingDemo", "1374");
        request.setParameter("sdm", "yes");
        request.setParameter("emergContact", "yes");
        request.setParameter("relation", "Parent");

        CtlRelationships parentRelation = new CtlRelationships();
        parentRelation.setValue("Parent");
        parentRelation.setMaleInverse("Son");
        parentRelation.setFemaleInverse("Daughter");
        when(ctlRelationshipsDao.findByValue("Parent")).thenReturn(parentRelation);

        Demographic origDemographic = new Demographic();
        origDemographic.setSex("M");
        when(demographicDao.getDemographicById(1373)).thenReturn(origDemographic);

        assertThat(send()).isEqualTo(PAGE);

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
        // Who decides for one patient, or is called for one patient, does not follow for the other.
        assertThat(persisted.get(0).getSubDecisionMaker()).isEqualTo("1");
        assertThat(persisted.get(0).getEmergencyContact()).isEqualTo("1");
        assertThat(persisted.get(1).getSubDecisionMaker()).isEqualTo("0");
        assertThat(persisted.get(1).getEmergencyContact()).isEqualTo("0");
        assertThat(persisted.get(0).getReciprocalToken()).matches("[0-9a-f-]{36}")
                .isEqualTo(persisted.get(1).getReciprocalToken());
    }
}
