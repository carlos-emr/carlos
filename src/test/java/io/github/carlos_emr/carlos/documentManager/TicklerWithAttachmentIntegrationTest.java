/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/** A new tickler and its attachment are stored together. The service commits for real, so the rows are deleted at the end. */
@Tag("integration")
@Tag("tickler")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicklerWithAttachmentIntegrationTest extends CarlosTestBase {

    private static final Map<DocumentType, Set<String>> THE_LAB = Map.of(DocumentType.LAB, Set.of("HL7:123"));

    @Autowired private TicklerDao ticklers;
    @Autowired private TicklerDocsDao attachments;
    @Autowired private SecurityInfoManager rights;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    private final PatientLabRoutingDao reports = mock(PatientLabRoutingDao.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private boolean providerIsOurs;
    private int patient;

    @BeforeEach
    void fileTheReport() {
        user.setLoggedInProvider(new Provider("999998"));
        patient = new TransactionTemplate(transactions).execute(_ -> {
            Demographic person = new Demographic();
            person.setFirstName("FAKE");
            person.setLastName("FAKE-Reminder");
            person.setPrefName("");
            person.setSex("F");
            em.persist(person);
            return person.getDemographicNo();
        });
        PatientLabRouting filed = new PatientLabRouting();
        filed.setLabNo(123);
        filed.setLabType("HL7");
        filed.setDemographicNo(patient);
        when(reports.findByLabNoAndLabType(123, "HL7")).thenReturn(List.of(filed));
        // The task names a provider, and the database asks for the record. Another test may have left it there.
        providerIsOurs = Boolean.TRUE.equals(new TransactionTemplate(transactions).execute(_ -> {
            if (em.find(Provider.class, "999998") != null) return false;
            Provider provider = new Provider("999998", "FAKE", "doctor", "F", "", "Tickler");
            provider.setStatus("1");
            em.persist(provider);
            return true;
        }));
    }

    @AfterEach
    void deleteTheRows() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            em.createQuery("DELETE FROM TicklerDocs d WHERE d.ticklerId IN"
                    + " (SELECT t.id FROM Tickler t WHERE t.demographicNo = :patient)").setParameter("patient", patient).executeUpdate();
            em.createQuery("DELETE FROM Tickler t WHERE t.demographicNo = :patient").setParameter("patient", patient).executeUpdate();
            em.remove(em.find(Demographic.class, patient));
            if (providerIsOurs) em.remove(em.find(Provider.class, "999998"));
        });
    }

    /** The service with its transactions, as Spring hands it out. */
    private TicklerAttachmentService service(TicklerDocsDao rows) {
        ProxyFactory proxy = new ProxyFactory(new TicklerAttachmentService(rows, rights, mock(DocumentDao.class), reports,
                mock(EFormDataDao.class), mock(HRMDocumentToDemographicDao.class), mock(FormsManager.class),
                mock(DocumentAttachmentManager.class), ticklers, mock(TicklerDocumentAccess.class)));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (TicklerAttachmentService) proxy.getProxy();
    }

    private Tickler reminder() {
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(patient);
        tickler.setMessage("FAKE reminder");
        tickler.setCreator("999998");
        tickler.setTaskAssignedTo("999998");
        return tickler;
    }

    private List<Tickler> stored() {
        return new TransactionTemplate(transactions).execute(_ -> ticklers.findActiveByDemographicNo(patient));
    }

    @Test
    void shouldStoreTheTickler_withItsAttachment() {
        service(attachments).createWithAttachments(user, reminder(), THE_LAB);

        assertThat(stored()).singleElement().satisfies(tickler ->
                assertThat(attachments.findByTicklerId(tickler.getId())).extracting(TicklerDocs::getDocumentNo).containsExactly(123));
    }

    @Test
    void shouldStoreNoTickler_whenItsAttachmentCannotBeStored() {
        TicklerDocsDao broken = mock(TicklerDocsDao.class);
        doThrow(new IllegalStateException("FAKE failure")).when(broken).persist(any());
        TicklerAttachmentService service = service(broken);
        Tickler reminder = reminder();

        assertThatThrownBy(() -> service.createWithAttachments(user, reminder, THE_LAB)).isInstanceOf(IllegalStateException.class);

        assertThat(stored()).isEmpty();
    }
}
