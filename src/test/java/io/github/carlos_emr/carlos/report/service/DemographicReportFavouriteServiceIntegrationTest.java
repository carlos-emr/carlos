/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.DemographicQueryFavouritesDao;
import io.github.carlos_emr.carlos.commn.model.DemographicQueryFavourite;
import io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("report")
@DisplayName("Saved queries of the demographic report")
@Transactional
class DemographicReportFavouriteServiceIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicQueryFavouritesDao favourites;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private DemographicReportFavouriteService service;

    @BeforeEach
    void setUp() {
        service = new DemographicReportFavouriteService(favourites);
    }

    @Test
    void shouldGiveTheFormBack_whenItWasSaved() {
        RptDemographicReport2Form form = form("FAKE \"A&B\" O'Neil");
        form.setFirstName(" FAKE-Pat ");
        form.setLastName(" FAKE-Smith ");
        form.setRosterStatus(new String[] {"RO", "<NR> & more"});
        form.setPatientStatus(new String[] {"AC"});
        form.setProviderNo(new String[] {"101", "102"});
        form.setSex(" 1 ");
        form.setDemoIds("41, 43");
        form.setAgeStyle("2");
        form.setOrderBy("Last Name");
        form.setResultNum("50");

        service.save(form);

        RptDemographicReport2Form expected = form(null);
        expected.setFirstName("FAKE-Pat");
        expected.setLastName("FAKE-Smith");
        expected.setRosterStatus(new String[] {"RO", "<NR> & more"});
        expected.setPatientStatus(new String[] {"AC"});
        expected.setProviderNo(new String[] {"101", "102"});
        expected.setSex("1");
        expected.setDemoIds("41, 43");
        assertThat(service.load(idOf("FAKE \"A&B\" O'Neil"))).get().usingRecursiveComparison().isEqualTo(expected);
    }

    /** The prevention reports and the import from an older system read these columns. */
    @Test
    void shouldStoreTheChoices_asXml() {
        service.save(form("FAKE saved"));

        DemographicQueryFavourite stored = favourites.find(idOf("FAKE saved"));
        assertThat(stored.getSelects()).contains("<item value=\"demographic_no\"/>", "<item value=\"last_name\"/>");
        assertThat(stored.getRosterStatus()).isEmpty();
        assertThat(stored.getStartYear()).isEqualTo("18m");
        assertThat(stored.getEndYear()).isEqualTo("24M");
        assertThat(stored.getArchived()).isEqualTo("1");
    }

    @Test
    void shouldGiveAnEmptyForm_forARowWithoutValues() {
        DemographicQueryFavourite empty = new DemographicQueryFavourite();
        empty.setSelects("");
        empty.setStartYear("");
        empty.setArchived("1");
        favourites.persist(empty);

        assertThat(service.load(empty.getId())).get().usingRecursiveComparison().isEqualTo(new RptDemographicReport2Form());
        assertThat(service.load(-1)).isEmpty();
    }

    @Test
    void shouldTakeOnlyTheChosenQueries_outOfTheList() {
        List.of("FAKE one", "FAKE two", "FAKE three").forEach(name -> service.save(form(name)));

        service.delete(List.of(idOf("FAKE one"), idOf("FAKE three"), -1));

        assertThat(service.all()).extracting(DemographicReportFavouriteService.Favourite::name).contains("FAKE two")
                .doesNotContain("FAKE one", "FAKE three");
        assertThat(favourites.findByArchived("0")).extracting(DemographicQueryFavourite::getQueryName)
                .contains("FAKE one", "FAKE three");
    }

    @Test
    void shouldStoreNothing_whenTheFormCannotBeUsed() {
        RptDemographicReport2Form unknown = form("FAKE refused");
        unknown.setSelect(new String[] {"unlisted_column"});
        RptDemographicReport2Form withoutEnd = form("FAKE refused");
        withoutEnd.setEndYear("");

        assertThatThrownBy(() -> service.save(unknown)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(withoutEnd)).isInstanceOf(IllegalArgumentException.class);

        assertThat(service.all()).extracting(DemographicReportFavouriteService.Favourite::name).doesNotContain("FAKE refused");
    }

    private Integer idOf(String name) {
        entityManager.flush();
        entityManager.clear();
        return service.all().stream().filter(saved -> name.equals(saved.name())).findFirst().orElseThrow().id();
    }

    private static RptDemographicReport2Form form(String name) {
        RptDemographicReport2Form form = new RptDemographicReport2Form();
        form.setSelect(new String[] {"demographic_no", "last_name"});
        form.setAge("4");
        form.setStartYear("18m");
        form.setEndYear("24M");
        form.setQueryName(name);
        return form;
    }
}
