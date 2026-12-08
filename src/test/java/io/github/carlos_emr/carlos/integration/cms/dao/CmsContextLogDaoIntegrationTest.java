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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The context management log: stable newest-first paging, each filter and the reference search.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("cms")
@Transactional
class CmsContextLogDaoIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "900101";
    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired
    private CmsContextLogDao logDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("read")
    @DisplayName("should page newest first without overlap when attempts share a time")
    void shouldPageWithoutOverlap_whenRowsShareTime() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(persist(PROVIDER, 90001, T0, "req-" + i).getId());
        }
        flushAndClear();

        List<Long> paged = new ArrayList<>();
        for (int offset = 0; offset < 6; offset += 2) {
            logDao.findFiltered(PROVIDER, null, null, null, null, offset, 2).forEach(row -> paged.add(row.getId()));
        }

        ids.sort(Comparator.reverseOrder());
        assertThat(paged).containsExactlyElementsOf(ids);
        assertThat(logDao.findFiltered(PROVIDER, null, null, null, null, 0, 0)).isEmpty();
    }

    @Test
    @Tag("filter")
    @DisplayName("should apply each filter on its own, with an inclusive start and an exclusive end")
    void shouldApplyEachFilter_whenGiven() {
        Long first = persist(PROVIDER, 90001, T0, "req-a").getId();
        Long second = persist(PROVIDER, null, T0.plusSeconds(60), "req-b").getId();
        Long other = persist("900102", 90001, T0.plusSeconds(120), "req-c").getId();
        flushAndClear();

        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, null, null, 0, 10))).containsExactly(second, first);
        assertThat(ids(logDao.findFiltered(null, 90001, null, T0, T0.plusSeconds(121), 0, 10)))
                .containsExactly(other, first);
        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, T0, T0.plusSeconds(60), 0, 10)))
                .containsExactly(first);
        assertThat(logDao.countFiltered(PROVIDER, null, null, null, null)).isEqualTo(2);
        assertThat(logDao.countFiltered(PROVIDER, 90001, null, null, null)).isEqualTo(1);
        assertThat(logDao.countFiltered(PROVIDER, null, null, T0.plusSeconds(60), null)).isEqualTo(1);
    }

    @Test
    @Tag("search")
    @DisplayName("should find an attempt by its request identifier or its support reference, exactly")
    void shouldMatchReference_byRequestIdOrSupportRef() {
        CmsContextLog row = persist(PROVIDER, 90001, T0, "req-ref-1");
        persist(PROVIDER, 90001, T0.plusSeconds(1), "req-ref-2");
        flushAndClear();

        assertThat(ids(logDao.findFiltered(PROVIDER, null, " req-ref-1 ", null, null, 0, 10)))
                .containsExactly(row.getId());
        assertThat(ids(logDao.findFiltered(PROVIDER, null, row.getSupportRef(), null, null, 0, 10)))
                .containsExactly(row.getId());
        assertThat(logDao.countFiltered(PROVIDER, null, "req-ref-1", null, null)).isEqualTo(1);
        assertThat(logDao.findFiltered(PROVIDER, null, "req-ref", null, null, 0, 10)).isEmpty();
    }

    @Test
    @Tag("create")
    @DisplayName("should store every column of an attempt")
    void shouldKeepEveryColumn_whenRowReloaded() {
        CmsContextLog row = persist(PROVIDER, 90001, T0, "req-full");
        row.setAttemptNo(2);
        row.setHubTopic("synthetic-topic");
        row.setHttpStatus(202);
        row.setErrorCodes("none");
        row.setCmsMessage("Accepted");
        row.setEmrMessage("Context sent.");
        row.setXCorrelationId("corr-full");
        row.setXLobTxId("lob-full");
        row.setGatewayClientId("synthetic-client");
        flushAndClear();

        CmsContextLog found = logDao.find(row.getId());

        assertThat(found.getCreatedAt()).isEqualTo(T0);
        assertThat(found.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(found.getServiceName()).isEqualTo("CMS");
        assertThat(found.getAction()).isEqualTo("Patient-open");
        assertThat(found.getAttemptNo()).isEqualTo(2);
        assertThat(found.getHubTopic()).isEqualTo("synthetic-topic");
        assertThat(found.getStatus()).isEqualTo("SUCCESS");
        assertThat(found.getHttpStatus()).isEqualTo(202);
        assertThat(found.getErrorCodes()).isEqualTo("none");
        assertThat(found.getCmsMessage()).isEqualTo("Accepted");
        assertThat(found.getEmrMessage()).isEqualTo("Context sent.");
        assertThat(found.getXRequestId()).isEqualTo("req-full");
        assertThat(found.getXCorrelationId()).isEqualTo("corr-full");
        assertThat(found.getXLobTxId()).isEqualTo("lob-full");
        assertThat(found.getGatewayClientId()).isEqualTo("synthetic-client");
        assertThat(found.getDemographicNo()).isEqualTo(90001);
        assertThat(found.getSupportRef()).isEqualTo("support-req-full");
        assertThat(found.getLastUpdateUser()).isEqualTo(PROVIDER);
        assertThat(found.getLastUpdateDate()).isEqualTo(T0);
    }

    private CmsContextLog persist(String providerNo, Integer demographicNo, Instant createdAt, String requestId) {
        CmsContextLog row = new CmsContextLog();
        row.setCreatedAt(createdAt);
        row.setProviderNo(providerNo);
        row.setServiceName("CMS");
        row.setAction("Patient-open");
        row.setStatus("SUCCESS");
        row.setXRequestId(requestId);
        row.setDemographicNo(demographicNo);
        row.setSupportRef("support-" + requestId);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(createdAt);
        logDao.persist(row);
        return row;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Long> ids(List<CmsContextLog> rows) {
        return rows.stream().map(CmsContextLog::getId).toList();
    }
}
