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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingOnReviewDiagPersister}, the optional
 * {@code addToPatientDx} clinical write extracted out of
 * {@link BillingOnReviewViewModelAssembler}.
 *
 * @since 2026-04-25
 */
@DisplayName("BillingOnReviewDiagPersister")
@Tag("unit")
@Tag("billing")
class BillingOnReviewDiagPersisterUnitTest extends CarlosUnitTestBase {

    @Mock
    private DxresearchDAO dxresearchDAO;
    @Mock
    private Icd9Dao icd9Dao;
    @Mock
    private UserPropertyDAO userPropertyDAO;

    private BillingOnReviewDiagPersister persister;
    private MockHttpServletRequest request;
    private AutoCloseable mockitoCloseable;
    private LogCapture logCapture;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        persister = new BillingOnReviewDiagPersister(dxresearchDAO, icd9Dao, userPropertyDAO);
        stubAddProperty("401");
        when(icd9Dao.findByCode("401")).thenReturn(new Icd9("401", "Essential hypertension"));
        request = new MockHttpServletRequest();

        logCapture = LogCapture.forLogger(BillingOnReviewDiagPersister.class);
    }

    private void stubAddProperty(String value) {
        when(userPropertyDAO.getProp(UserProperty.CODE_TO_ADD_PATIENTDX)).thenReturn(property(value));
    }

    private void stubMatchProperty(String value) {
        when(userPropertyDAO.getProp(UserProperty.CODE_TO_MATCH_PATIENTDX)).thenReturn(property(value));
    }

    private static UserProperty property(String value) {
        if (value == null) {
            return null;
        }
        UserProperty p = new UserProperty();
        p.setValue(value);
        return p;
    }

    private void requestRegistryAdd(String dxCode, String match) {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", dxCode);
        if (match != null) {
            request.setParameter("codeMatchToPatientDx", match);
        }
        request.setParameter("demographic_no", "1");
    }

    private void assertRefused() {
        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("disease registry")
                .satisfies(e -> assertThat(((BillingValidationException) e).publicReason())
                        .isEqualTo(BillingValidationException.PublicReason.REGISTRY_CODE_NOT_OFFERED));
        verify(dxresearchDAO, never()).save(any());
        assertThat(logCapture.messages()).containsExactly("addToPatientDx refused: code not offered for the registry");
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            if (logCapture != null) {
                assertThat(logCapture.events()).allSatisfy(event -> {
                    assertThat(event.getThrown()).isNull();
                    assertThat(event.getMessage().getFormattedMessage())
                            .doesNotContain("401", "PRIVATE_PATIENT", "duplicate key", "different object", "simulated");
                    Object[] parameters = event.getMessage().getParameters();
                    if (parameters != null) {
                        assertThat(parameters).allSatisfy(parameter -> assertThat(parameter).isIn(
                                "DataIntegrityViolationException", "NonUniqueObjectException", "IllegalStateException"));
                    }
                });
            }
        } finally {
            try { if (mockitoCloseable != null) mockitoCloseable.close(); }
            finally { if (logCapture != null) logCapture.close(); }
        }
    }

    @Test
    void shouldNotPersist_whenAddToPatientDxNotRequested() {
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");

        persister.persistIfRequested(request, "999998");

        verify(dxresearchDAO, never()).save(any());
    }

    @Test
    void shouldPersist_whenAddToPatientDxRequested() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        Dxresearch saved = captor.getValue();
        assertThat(saved.getDemographicNo()).isEqualTo(1);
        assertThat(saved.getDxresearchCode()).isEqualTo("401");
        assertThat(saved.getCodingSystem()).isEqualTo("icd9");
        assertThat(saved.getProviderNo()).isEqualTo("999998");
    }

    @Test
    void shouldPreferCodeMatchToPatientDx_whenBothFieldsProvided() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("codeMatchToPatientDx", "4011");
        request.setParameter("demographic_no", "1");
        stubMatchProperty("401:4011");
        when(icd9Dao.findByCode("4011")).thenReturn(new Icd9("4011", "Benign hypertension"));

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        assertThat(captor.getValue().getDxresearchCode()).isEqualTo("4011");
    }

    @Test
    void shouldRefuseRegistryWrite_whenCodeIsNotConfiguredForAdding() {
        stubAddProperty("250");
        requestRegistryAdd("401", null);
        assertRefused();
    }

    @Test
    void shouldRefuseRegistryWrite_whenNoPropertyIsConfigured() {
        when(userPropertyDAO.getProp(UserProperty.CODE_TO_ADD_PATIENTDX)).thenReturn(null);
        when(userPropertyDAO.getProp(UserProperty.CODE_TO_MATCH_PATIENTDX)).thenReturn(null);
        requestRegistryAdd("401", null);
        assertRefused();
    }

    @Test
    void shouldRefuseRegistryWrite_whenCodeIsNotInIcd9Table() {
        when(icd9Dao.findByCode("401")).thenReturn(null);
        requestRegistryAdd("401", null);
        assertRefused();
    }

    @Test
    void shouldRefuseRegistryWrite_whenPostedMatchDiffersFromConfiguredMatch() {
        stubMatchProperty("401:4011");
        when(icd9Dao.findByCode("250")).thenReturn(new Icd9("250", "Diabetes"));
        requestRegistryAdd("401", "250");
        assertRefused();
    }

    @Test
    void shouldRefuseRegistryWrite_whenMatchPostedButNoMatchPropertyConfigured() {
        when(userPropertyDAO.getProp(UserProperty.CODE_TO_MATCH_PATIENTDX)).thenReturn(null);
        requestRegistryAdd("401", "4011");
        assertRefused();
    }

    @Test
    void shouldSaveConfiguredMatch_whenMatchIsConfiguredAndKnown() {
        stubMatchProperty("250, 401 : 4011");
        when(icd9Dao.findByCode("4011")).thenReturn(new Icd9("4011", "Benign hypertension"));
        requestRegistryAdd("401", "4011");

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        assertThat(captor.getValue().getDxresearchCode()).isEqualTo("4011");
        assertThat(captor.getValue().getCodingSystem()).isEqualTo("icd9");
    }

    @Test
    void shouldSaveCodeItself_whenMatchEntryHasEmptyMatchAndNoMatchPosted() {
        stubAddProperty("250");
        stubMatchProperty("401:");
        requestRegistryAdd("401", null);

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        assertThat(captor.getValue().getDxresearchCode()).isEqualTo("401");
    }

    @Test
    void shouldRefuseRegistryWrite_whenEmptyMatchEntryIsForAnotherCode() {
        stubAddProperty("250");
        stubMatchProperty("999:");
        requestRegistryAdd("401", null);
        assertRefused();
    }

    @Test
    void shouldUseLaterMatchPair_whenSameCodeIsListedTwice() {
        stubMatchProperty("401:4011,401:4012");
        when(icd9Dao.findByCode("4012")).thenReturn(new Icd9("4012", "Hypertensive heart disease"));
        requestRegistryAdd("401", "4012");

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        assertThat(captor.getValue().getDxresearchCode()).isEqualTo("4012");
    }

    @Test
    void shouldSave_whenAddListHasSpacesAroundCode() {
        stubAddProperty(" 250 , 401 ");
        requestRegistryAdd("401", null);

        persister.persistIfRequested(request, "999998");

        ArgumentCaptor<Dxresearch> captor = ArgumentCaptor.forClass(Dxresearch.class);
        verify(dxresearchDAO, times(1)).save(captor.capture());
        assertThat(captor.getValue().getDxresearchCode()).isEqualTo("401");
    }

    @Test
    void shouldThrow_whenOptedInButDemoNoMissing() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        // demographic_no missing

        // Audit-trail integrity: opt-in clinical write with no demographic_no
        // must throw so the validation-error JSP surfaces the rejection
        // rather than the form quietly returning OK while saving nothing.
        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("demographic_no is missing");

        verify(dxresearchDAO, never()).save(any());
        assertThat(logCapture.events()).anyMatch(evt ->
                evt.getLevel() == Level.ERROR
                && evt.getMessage().getFormattedMessage().contains("demographic_no"));
    }

    @Test
    void shouldThrow_whenOptedInButBothDxFieldsEmpty() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("demographic_no", "1");
        // both dxCode and codeMatchToPatientDx missing

        // Same loud-failure contract as the missing-demographic case above.
        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("no diagnostic code was supplied");

        verify(dxresearchDAO, never()).save(any());
        assertThat(logCapture.events()).anyMatch(evt ->
                evt.getLevel() == Level.ERROR
                && evt.getMessage().getFormattedMessage().contains("dx code"));
    }

    /**
     * Audit-trail integrity: silently dropping the write on a non-numeric
     * demographic_no would leave the provider believing the dx was added
     * when it wasn't. Throw to surface the bug.
     */
    @Test
    void shouldThrow_whenDemoNoIsNonNumeric() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "PRIVATE_PATIENT");

        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("non-numeric demographic_no");

        verify(dxresearchDAO, never()).save(any());
    }

    /**
     * A duplicate (demoNo, dxCode, status='A') row violates the unique
     * constraint via {@link org.springframework.dao.DataIntegrityViolationException}.
     * The persister must surface that as a {@link BillingValidationException}
     * so the user gets the friendly "already in registry" page rather than
     * the generic CARLOS Error 500.
     */
    @Test
    void shouldTranslateDataIntegrityViolation_intoBillingValidationException() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");
        doThrow(new org.springframework.dao.DataIntegrityViolationException(
                "duplicate key (1, 401, A)"))
                .when(dxresearchDAO).save(any());

        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Could not save dx")
                .hasMessageContaining("401")
                .hasMessageContaining("already");
    }

    /**
     * A Hibernate session conflict ({@link org.hibernate.NonUniqueObjectException})
     * during save must produce a friendly "reload the chart" message — the
     * user can't recover without reloading session-bound state.
     */
    @Test
    void shouldTranslateNonUniqueObjectException_intoBillingValidationException() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");
        doThrow(new org.hibernate.NonUniqueObjectException(
                "different object with same id", 1, "Dxresearch"))
                .when(dxresearchDAO).save(any());

        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("session conflict")
                .hasMessageContaining("reload the chart");
    }

    /**
     * Catch-all for transient JDBC outages, lock-wait timeouts, etc. Without
     * this catch the user would see the generic CARLOS Error 500 page and
     * have no signal that the dx was *not* added. The translation to
     * BillingValidationException routes to the actionable retry page.
     */
    @Test
    void shouldTranslateGenericRuntimeException_intoBillingValidationException() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");
        doThrow(new IllegalStateException("simulated lock-wait timeout"))
                .when(dxresearchDAO).save(any());

        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Could not save dx")
                .hasMessageContaining("please retry");
    }

    @Test
    void shouldPropagateSecurityException_whenDxSaveRejectsAccess() {
        request.setParameter("addToPatientDx", "yes");
        request.setParameter("dxCode", "401");
        request.setParameter("demographic_no", "1");
        doThrow(new SecurityException("access denied"))
                .when(dxresearchDAO).save(any());

        assertThatThrownBy(() -> persister.persistIfRequested(request, "999998"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("access denied");
    }

    /**
     * Locks in the Spring {@link org.springframework.stereotype.Service}
     * annotation. The production no-arg ctor of
     * {@code ViewBillingOnReview2Action} resolves this class via
     * {@code SpringUtils.getBean(BillingOnReviewDiagPersister.class)} — without
     * the {@code @Service} stereotype the bean isn't registered and the
     * constructor throws {@code NoSuchBeanDefinitionException}, which Struts
     * surfaces as a 500 on {@code billing/CA/ON/ViewBillingONReview} (issue
     * #1921). Mock-mode unit tests don't catch this because they
     * {@code registerMock(BillingOnReviewDiagPersister.class, ...)} on the
     * test SpringUtils stub.
     */
    @Test
    void shouldBeAnnotatedAsSpringServiceBean_so1921StaysFixed() {
        assertThat(BillingOnReviewDiagPersister.class)
                .as("BillingOnReviewDiagPersister must be a registered Spring bean " +
                    "for ViewBillingOnReview2Action's no-arg ctor to succeed (#1921)")
                .hasAnnotation(org.springframework.stereotype.Service.class);
    }

    /**
     * The constructor-injection ctor must be {@code public} so Struts2's
     * {@code SpringObjectFactory} (and Spring's autowire-by-constructor) can
     * instantiate the bean. A package-private ctor was the secondary cause of
     * #1921 — even with {@code @Service} present, Spring can't always
     * reflectively invoke a package-private ctor across class loaders.
     */
    @Test
    void shouldExposePublicConstructor_forSpringInstantiation() throws Exception {
        java.lang.reflect.Constructor<BillingOnReviewDiagPersister> ctor =
                BillingOnReviewDiagPersister.class.getDeclaredConstructor(DxresearchDAO.class, Icd9Dao.class, UserPropertyDAO.class);
        assertThat(java.lang.reflect.Modifier.isPublic(ctor.getModifiers()))
                .as("Three-argument ctor must be public for Spring DI (#1921)")
                .isTrue();
    }
}
