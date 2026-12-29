/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;

import cds.OmdCdsDocument;
import cds.ProblemListDocument.ProblemList;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.IchppccodeDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.model.Ichppccode;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/** Runs the legacy patient export for charts whose problems are coded in the second shipped coding system. */
@Tag("unit")
@Tag("demographic")
class DemographicExportControllerEpisodeCodeUnitTest extends DemographicExportExecuteUnitTestBase {

    private static final int PATIENT = 101;

    private DxresearchDAO registry;
    private EpisodeDao episodes;

    @BeforeEach
    void setUpProblemSources() {
        registry = createAndRegisterMock(DxresearchDAO.class);
        episodes = createAndRegisterMock(EpisodeDao.class);
        Ichppccode fever = new Ichppccode();
        fever.setId("A03");
        fever.setDescription("FAKE fever");
        when(createAndRegisterMock(IchppccodeDao.class).findByCode("A03")).thenReturn(fever);
        // The application registers this data access object under another bean name than the coding system's.
        springUtilsMock.when(() -> SpringUtils.getBean(anyString()))
                .thenAnswer(call -> { throw new NoSuchBeanDefinitionException(call.<String>getArgument(0)); });
        when(request.getParameter("exReportsReceived")).thenReturn(null);
        when(request.getParameter("exProblemList")).thenReturn("on");
        chart(PATIENT, "FAKE-Ann");
    }

    @Test
    void shouldExportTheCodeAndItsDescription_forAnEpisodeCodedInIchppc() throws Exception {
        when(episodes.findAll(PATIENT)).thenReturn(List.of(episode("ichppccode", "A03")));

        ProblemList problem = exportedProblem();

        assertThat(problem.getDiagnosisCode().getStandardCodingSystem()).isEqualTo("ichppccode");
        assertThat(problem.getDiagnosisCode().getStandardCode()).isEqualTo("A03");
        assertThat(problem.getDiagnosisCode().getStandardCodeDescription()).isEqualTo("FAKE fever");
    }

    @Test
    void shouldExportTheEpisodeWithoutDescription_whenItsCodingSystemIsUnknown() throws Exception {
        when(episodes.findAll(PATIENT)).thenReturn(List.of(episode("retired-system", "Z9")));

        ProblemList problem = exportedProblem();

        assertThat(problem.getDiagnosisCode().getStandardCode()).isEqualTo("Z9");
        assertThat(problem.getDiagnosisCode().getStandardCodeDescription()).isNull();
    }

    @Test
    void shouldExportTheDescription_forARegistryEntryCodedInIchppc() throws Exception {
        Dxresearch entry = new Dxresearch();
        entry.setCodingSystem("ichppccode");
        entry.setDxresearchCode("A03");
        entry.setStatus('A');
        when(registry.getDxResearchItemsByPatient(any())).thenReturn(List.of(entry));

        assertThat(exportedProblem().getDiagnosisCode().getStandardCodeDescription()).isEqualTo("FAKE fever");
    }

    private static Episode episode(String codingSystem, String code) {
        Episode episode = new Episode();
        episode.setDemographicNo(PATIENT);
        episode.setCodingSystem(codingSystem);
        episode.setCode(code);
        episode.setDescription("FAKE episode");
        episode.setStatus("Current");
        return episode;
    }

    private ProblemList exportedProblem() throws Exception {
        assertThat(action.execute(request, response, Forms.of(DemographicExportForm.class, form), PageRequests.messages())).isEqualTo(PageSupport.NONE);
        String patientFile = patientXml(PATIENT, "FAKE-Ann");
        assertThat(streamedArchive()).containsKey(patientFile);
        OmdCdsDocument document = LegacyXmlBeans.parse(OmdCdsDocument.class, OmdCdsDocument.type,
                new String(streamedArchive().get(patientFile), StandardCharsets.UTF_8));
        ProblemList[] problems = document.getOmdCds().getPatientRecord().getProblemListArray();
        assertThat(problems).hasSize(1);
        return problems[0];
    }
}
