/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * The stand-in for the form handler and the rows come from BpmhFormRetrieve2ActionUnitTest.java.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service.BpmhSubmissionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * A draft page that was opened before its medications were sent as aligned lists names every value by the row it
 * belongs to: {@code form.drugs[0].id} and so on. Such a page must still save each medication as it shows it.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("form")
class BpmhIndexedRowsUnitTest extends CarlosUnitTestBase {

    private final BpmhForm2Handler handler = mock(BpmhForm2Handler.class);
    private BpmhForm2Bean submitted;

    @BeforeEach
    void allowThePatient() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        BpmhForm2Bean chart = new BpmhForm2Bean();
        chart.setReviewToken("reviewed");
        when(handler.getBpmhFormBean()).thenReturn(chart);
        when(handler.savePreparedHistory(any())).thenReturn(42);
    }

    /** Sends a new draft with these fields; {@link #submitted} is then what the form is saved from. */
    private MockHttpServletResponse save(String... fields) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(BpmhFormRetrieveController.class, this::controller)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/formBPMHSave");
            request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                    FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/999998"));
            request.setParameter("demographic_no", "1001");
            request.setParameter("form.demographicNo", "1001");
            request.setParameter("form.formId", "0");
            request.setParameter("form.reviewToken", "reviewed");
            for (int i = 0; i < fields.length; i += 2) {
                request.addParameter(fields[i], fields[i + 1]);
            }
            return pages.send(request);
        }
    }

    private BpmhFormRetrieveController controller() {
        BpmhSubmissionService service = new BpmhSubmissionService(
                registered(SecurityInfoManager.class), registered(PlatformTransactionManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.AllergyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicCustDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DrugReasonDao.class),
                mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9Dao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicContactDao.class),
                mock(io.github.carlos_emr.carlos.form.OriginalFormTable.class),
                mock(io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class),
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService.class)) {
            @Override
            protected <T> T inReviewTransaction(Supplier<T> work) {
                return work.get();
            }

            @Override
            public BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
                submitted = bean;
                return handler;
            }
        };
        return new BpmhFormRetrieveController(registered(SecurityInfoManager.class), service);
    }

    private void assertSaved(MockHttpServletResponse response) {
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=");
        verify(handler).savePreparedHistory(any());
    }

    @Test
    void shouldSaveEveryValueOfARow_fromTheChartOrReported() throws Exception {
        MockHttpServletResponse response = save(
                "form.drugs[0].id", "55", "form.drugs[0].reviewedVersion", "chart version",
                "form.drugs[0].instruction", "Continue until reviewed", "form.drugs[0].patientReportedUse", "One daily",
                "form.drugs[1].id", "", "form.drugs[1].reportedMedication", "FAKE supplement",
                "form.drugs[1].instruction", "Verify", "form.drugs[1].patientReportedUse", "With meals");

        assertSaved(response);
        assertThat(submitted.getDrugs()).extracting(BpmhDrug::getId, BpmhDrug::getReviewedVersion,
                        BpmhDrug::getReportedMedication, BpmhDrug::getPatientReportedUse, BpmhDrug::getInstruction)
                .containsExactly(tuple("55", "chart version", null, "One daily", "Continue until reviewed"),
                        tuple(null, null, "FAKE supplement", "With meals", "Verify"));
    }

    @Test
    void shouldKeepTheOrderOfThePage_inWhateverOrderTheValuesArrive() throws Exception {
        String[] backwards = IntStream.iterate(11, row -> row >= 0, row -> row - 1).boxed()
                .flatMap(row -> List.of("form.drugs[" + row + "].id", String.valueOf(100 + row)).stream()).toArray(String[]::new);

        assertSaved(save(backwards));

        assertThat(submitted.getDrugs()).extracting(BpmhDrug::getId)
                .containsExactly("100", "101", "102", "103", "104", "105", "106", "107", "108", "109", "110", "111");
    }

    @Test
    void shouldSaveTheOtherRows_whenThePageLeftOneOut() throws Exception {
        assertSaved(save("form.drugs[2].id", "57", "form.drugs[0].id", "55"));

        assertThat(submitted.getDrugs()).extracting(BpmhDrug::getId).containsExactly("55", "57");
    }

    /** Between the two versions a page named the medication by its row and sent the texts as aligned lists. */
    @Test
    void shouldJoinTheTexts_withTheMedicationOfTheirRow() throws Exception {
        assertSaved(save("form.drugs[0].id", "55", "form.drugs[0].reviewedVersion", "chart version", "form.drugs[1].id", "",
                "bpmhRowIndex", "1", "bpmhRowIndex", "0",
                "bpmhReportedMedication", "FAKE supplement", "bpmhReportedMedication", "",
                "bpmhReportedUse", "With meals", "bpmhReportedUse", "One daily",
                "bpmhInstruction", "Verify", "bpmhInstruction", "Continue until reviewed"));

        assertThat(submitted.getDrugs()).extracting(BpmhDrug::getId, BpmhDrug::getReviewedVersion,
                        BpmhDrug::getReportedMedication, BpmhDrug::getPatientReportedUse, BpmhDrug::getInstruction)
                .containsExactly(tuple(null, null, "FAKE supplement", "With meals", "Verify"),
                        tuple("55", "chart version", null, "One daily", "Continue until reviewed"));
    }

    @Test
    void shouldRefuseTheDraft_whenItNamesMedicationsInBothWays() throws Exception {
        MockHttpServletResponse response = save("form.drugs[0].id", "55",
                "bpmhMedicationId", "56", "bpmhReviewedVersion", "chart version", "bpmhReportedMedication", "",
                "bpmhReportedUse", "One daily", "bpmhInstruction", "Verify");

        assertThat(response.getStatus()).isEqualTo(400);
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldTakeNothingElse_thatARequestNamesForARow() throws Exception {
        assertSaved(save("form.drugs[0].id", "55", "form.drugs[0].what", "FAKE", "form.drugs[0].reviewChanged", "true",
                "form.drugs[256].id", "56", "form.drugs[-1].id", "57", "form.drugs[1000].id", "58", "other.drugs[1].id", "59"));

        assertThat(submitted.getDrugs()).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo("55");
            assertThat(row.getWhat()).isEmpty();
            assertThat(row.isReviewChanged()).isFalse();
        });
    }
}
