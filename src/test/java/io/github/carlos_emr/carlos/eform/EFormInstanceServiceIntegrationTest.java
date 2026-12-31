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
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.GroupMembersDao;
import io.github.carlos_emr.carlos.commn.dao.GroupsDao;
import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationResponse;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException.Reason;
import io.github.carlos_emr.carlos.eform.util.EFormBrowserPdfService;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogActionTestHooks;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.EformDataManagerImpl;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessagingManagerImpl;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Database integration tests for {@link EFormInstanceService} exercising the real JPA/Hibernate
 * DAOs ({@link EFormDao}, {@link EFormDataDao}, {@link EFormValueDao}, {@link EFormDocsDao},
 * {@link ConsultDocsDao}, {@link DemographicDao}), {@link EformDataManagerImpl}, and Spring
 * {@link Transactional} proxy boundaries.
 *
 * @since 2026-11-27
 */
@Tag("integration")
@Tag("eform")
@Tag("create")
@Tag("read")
@Tag("update")
@Tag("delete")
@DisplayName("EFormInstanceService database integration")
@Isolated("Temporarily binds LogAction to this Spring test context")
class EFormInstanceServiceIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final String CONTEXT = "/carlos";
    private static final String TEMPLATE_HTML = "<html><body><form>"
            + "<input type=\"text\" name=\"bp\" value=\"\">"
            + "<textarea name=\"note\">template default</textarea>"
            + "<select name=\"status\">"
            + "<option>Normal</option>"
            + "<option value=\"\">Not assessed</option>"
            + "</select>"
            + "<input type=\"checkbox\" name=\"smoker\" value=\"yes\" checked>"
            + "</form></body></html>";

    /** FAKE providers this class inserts as message recipients, and removes again. */
    private static final String RECIPIENT = "990417";
    private static final String COLLEAGUE = "990418";
    private static final String MESSAGE_SUBJECT = "FAKE-Revision-Notice";
    /** A FAKE document number attached to the form that the refused revision would have copied. */
    private static final int ATTACHED_DOCUMENT = 990419;
    private static final String MESSAGE_TEMPLATE_HTML = TEMPLATE_HTML.replace("</body>",
            "<!-- <template><message><subject>" + MESSAGE_SUBJECT + "</subject><sendto>" + RECIPIENT + ", "
                    + COLLEAGUE + "</sendto><content>FAKE blood pressure recorded</content></message></template> -->"
                    + "</body>");

    @Autowired
    private EFormDao eFormDao;
    @Autowired
    private EFormDataDao eFormDataDao;
    @Autowired
    private EFormValueDao eFormValueDao;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private EFormDocsDao eFormDocsDao;
    @Autowired
    private ConsultDocsDao consultDocsDao;
    @Autowired
    private ConsultResponseDocDao consultResponseDocDao;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private OscarLogDao previousAuditDao;

    @BeforeEach
    void bindAuditDao() {
        // A preceding test can leave a DAO from a different Spring context in LogAction's cache.
        // Strict audit writes must use the same transaction manager as the form under test.
        previousAuditDao = (OscarLogDao) ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        LogActionTestHooks.useOscarLogDao(getBean(OscarLogDao.class));
    }

    @AfterEach
    void restoreAuditDao() {
        LogActionTestHooks.useOscarLogDao(previousAuditDao);
    }

    private EFormInstanceService buildTransactionalService(int... allowedPatients) {
        return buildTransactionalService(grantedPermissions(allowedPatients));
    }

    private SecurityInfoManager grantedPermissions(int... allowedPatients) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), anyString(), nullable(String.class)))
                .thenReturn(true);
        for (int demographicNo : allowedPatients) {
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq(SecurityInfoManager.WRITE),
                    eq(String.valueOf(demographicNo)))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(demographicNo))).thenReturn(true);
        }
        return security;
    }

    private EFormInstanceService buildTransactionalService(SecurityInfoManager security) {
        EformDataManagerImpl dataManager = new EformDataManagerImpl(security, mock(EFormBrowserPdfService.class));
        ReflectionTestUtils.setField(dataManager, "eFormDataDao", eFormDataDao);

        EFormInstanceService target = new EFormInstanceService(security, dataManager, eFormDao, eFormDataDao,
                eFormValueDao, demographicDao, eFormDocsDao, consultDocsDao, consultResponseDocDao, mock(EctProgramManager.class));

        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (EFormInstanceService) proxyFactory.getProxy();
    }

    private LoggedInInfo buildCaller() {
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        when(caller.getIp()).thenReturn("127.0.0.1");
        return caller;
    }

    private int persistPatient(String firstName, String lastName) {
        Demographic demographic = new Demographic();
        demographic.setFirstName(firstName);
        demographic.setLastName(lastName);
        demographic.setSex("U");
        demographic.setPrefName("");
        demographic.setProviderNo(PROVIDER_NO);
        entityManager.persist(demographic);
        entityManager.flush();
        return demographic.getDemographicNo();
    }

    private int persistTemplate(String name, boolean showLatestFormOnly) {
        return persistTemplate(name, showLatestFormOnly, TEMPLATE_HTML);
    }

    private int persistTemplate(String name, boolean showLatestFormOnly, String formHtml) {
        EForm template = new EForm();
        template.setFormName(name);
        template.setFileName(name + ".html");
        template.setSubject("Default subject");
        template.setFormHtml(formHtml);
        template.setCurrent(true);
        template.setShowLatestFormOnly(showLatestFormOnly);
        template.setPatientIndependent(false);
        template.setCreator(PROVIDER_NO);
        template.setFormDate(new Date());
        template.setFormTime(new Date());
        eFormDao.persist(template);
        entityManager.flush();
        hibernateTemplate.flush();
        return template.getId();
    }

    @Nested
    @Transactional
    @DisplayName("lifecycle and attachments")
    class LifecycleAndAttachments {

        private EFormInstanceService service;
        private LoggedInInfo caller;
        private int patient;
        private int otherPatient;
        private int activeTemplateId;

        @BeforeEach
        void setUp() {
            patient = persistPatient("FAKE-EForm", "FAKE-PatientOne");
            otherPatient = persistPatient("FAKE-EForm", "FAKE-PatientTwo");
            activeTemplateId = persistTemplate("FAKE-InstanceTemplate", false);
            caller = buildCaller();
            service = buildTransactionalService(patient, otherPatient);
        }

        @Test
        void shouldKeepTheOwnerRetiredAndLinksIntact_whenASuccessorChainIsInvalid() {
            EFormData owner = service.create(caller, activeTemplateId, patient, "Owner", Map.of(), CONTEXT);
            EFormData child = service.create(caller, activeTemplateId, patient, "Child", Map.of(), CONTEXT);
            EFormData invalid = service.create(caller, activeTemplateId, patient, "Invalid", Map.of(), CONTEXT);
            EFormData foreign = service.create(caller, activeTemplateId, otherPatient, "Other", Map.of(), CONTEXT);
            int fdid = owner.getId();
            eFormDocsDao.persist(new EFormDocs(fdid, child.getId(), EFormDocs.DOCTYPE_EFORM, PROVIDER_NO));
            eFormDocsDao.persist(new EFormDocs(fdid, invalid.getId(), EFormDocs.DOCTYPE_EFORM, PROVIDER_NO));
            service.delete(caller, fdid);
            entityManager.flush();
            service.revise(caller, child.getId(), null, Map.of("bp", "110/75"), CONTEXT);
            for (int invalidTarget : List.of(invalid.getId(), foreign.getId(), -1)) {
                eFormDataDao.find(invalid.getId()).retireForRevision(invalidTarget);
                entityManager.flush();
                entityManager.clear();
                assertThat(eFormDataDao.restoreDeleted(fdid)).isFalse();
                entityManager.flush();
                entityManager.clear();
                assertThat(eFormDataDao.find(fdid).isCurrent()).isFalse();
                assertThat(eFormDocsDao.findByFdidIdDocType(fdid, EFormDocs.DOCTYPE_EFORM))
                        .extracting(EFormDocs::getDocumentNo).containsExactlyInAnyOrder(child.getId(), invalid.getId());
            }
        }

        @Test
        void shouldRefreshTheLockedForm_whenAttachmentPreflightSawThePredecessor() {
            EFormData original = service.create(caller, activeTemplateId, patient, null, Map.of("bp", "120/80"), CONTEXT);
            EFormData newer = service.create(caller, activeTemplateId, patient, null, Map.of("bp", "118/78"), CONTEXT);
            entityManager.flush();
            int fdid = original.getId();
            EFormData preflight = eFormDataDao.find(fdid);
            // A bulk update bypasses the first-level cache, reproducing the stale managed
            // object held when another writer completes a revision before the picker saves.
            int updated = entityManager.createQuery("update EFormData f set f.current=false, "
                            + "f.replacedByFdid=:newer where f.id=:fdid")
                    .setParameter("newer", newer.getId()).setParameter("fdid", fdid).executeUpdate();
            assertThat(updated).isOne();
            assertThat(preflight.isCurrent()).isTrue();

            EFormData locked = eFormDataDao.lockForAttachmentSync(fdid);
            assertThat(locked.isCurrent()).isFalse();
            assertThat(locked.getReplacedByFdid()).isEqualTo(newer.getId());
            assertThat(eFormDataDao.restoreDeleted(fdid)).isFalse();
            assertThat(eFormDataDao.restoreDeleted(-1)).isFalse();
        }

        @Test
        void shouldKeepSurvivorsUntilAnExplicitChange_whenTheTemplateDropsABlankFirstChoice() {
            EForm template = eFormDao.findById(activeTemplateId);
            template.setFormHtml("<form><select multiple name=sites><option selected value=''>None</option>"
                    + "<option selected>B</option><option selected>C</option></select></form>");
            eFormDao.merge(template);
            EFormData original = service.create(caller, activeTemplateId, patient, null, Map.of(), CONTEXT);
            template.setFormHtml("<form><select multiple name=sites><option selected>A</option>"
                    + "<option>B</option><option>C</option></select></form>");
            eFormDao.merge(template);
            entityManager.flush();
            entityManager.clear();

            int id = original.getId();
            for (int i = 0; i < 2; i++) {
                id = service.revise(caller, id, null, Map.of("sites", ""), CONTEXT).getId();
                entityManager.flush();
                entityManager.clear();
                assertThat(Jsoup.parse(eFormDataDao.find(id).getFormData()).select("option[selected]").eachText())
                        .containsExactly("B", "C");
                assertThat(eFormValueDao.findByFormDataId(id)).isEmpty();
            }

            int changed = service.revise(caller, id, null, Map.of("sites", "C"), CONTEXT).getId();
            entityManager.flush();
            entityManager.clear();
            assertThat(Jsoup.parse(eFormDataDao.find(changed).getFormData()).select("option[selected]").eachText())
                    .containsExactly("C");
            assertThat(eFormValueDao.findByFormDataId(changed)).extracting(v -> v.getVarValue()).containsExactly("C");
        }

        @Test
        void shouldLeaveOriginalAndItsValueIntact_whenTemplateDropsTheSavedChoice() {
            EFormData original = service.create(caller, activeTemplateId, patient, null, Map.of("status", "Normal"), CONTEXT);
            EForm template = eFormDao.findById(activeTemplateId);
            template.setFormHtml(TEMPLATE_HTML.replace("<option>Normal</option>", "<option>Abnormal</option>"));
            eFormDao.merge(template);
            entityManager.flush();
            entityManager.clear();

            int fdid = original.getId();
            Map<String, String> values = Map.of("status", "Normal");
            assertThatThrownBy(() -> service.revise(caller, fdid, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(error -> ((EFormInstanceException) error).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
            entityManager.flush();
            entityManager.clear();

            assertThat(eFormDataDao.find(fdid).isCurrent()).isTrue();
            assertThat(eFormValueDao.findByFormDataId(fdid)).extracting(v -> v.getVarValue()).containsExactly("Normal");
            assertThat(eFormDataDao.latestCurrentIdForUpdate(patient, activeTemplateId)).isEqualTo(fdid);
        }

        @Test
        void shouldLeaveUnrelatedLinksIntact_whenAnOldDocumentNumberMatchesAnotherPatient() {
            var child = service.create(caller, activeTemplateId, patient, "Child", Map.of(), CONTEXT);
            var parent = service.create(caller, activeTemplateId, otherPatient, "Other", Map.of(), CONTEXT);
            var foreignRequest = new ConsultationRequest();
            foreignRequest.setDemographicId(otherPatient);
            foreignRequest.setProviderNo(PROVIDER_NO);
            foreignRequest.setReferralDate(new Date());
            foreignRequest.setServiceId(1);
            foreignRequest.setStatus("1");
            entityManager.persist(foreignRequest);
            var foreignResponse = new ConsultationResponse();
            foreignResponse.setDemographicNo(otherPatient);
            foreignResponse.setProviderNo(PROVIDER_NO);
            entityManager.persist(foreignResponse);
            entityManager.flush();
            var request = new ConsultDocs(foreignRequest.getId(), child.getId(), "E", PROVIDER_NO);
            var response = new ConsultResponseDoc(foreignResponse.getId(), child.getId(), "E", PROVIDER_NO);
            var form = new EFormDocs(parent.getId(), child.getId(), "E", PROVIDER_NO);
            entityManager.persist(request);
            entityManager.persist(response);
            entityManager.persist(form);
            entityManager.flush();
            entityManager.clear();

            // No consultation belongs to this patient, so this revision only needs eForm authority.
            var revised = service.revise(caller, child.getId(), null, Map.of("bp", "120/80"), CONTEXT, false);
            entityManager.flush();
            entityManager.clear();
            assertThat(revised.getId()).isNotEqualTo(child.getId());
            assertThat(consultDocsDao.find(request.getId()).getDocumentNo()).isEqualTo(child.getId());
            assertThat(consultResponseDocDao.find(response.getId()).getDocumentNo()).isEqualTo(child.getId());
            assertThat(eFormDocsDao.find(form.getId()).getDocumentNo()).isEqualTo(child.getId());
        }

        @Test
        void shouldKeepLegacySourceLookup_whenANativeLabHasOneCurrentRoute() {
            var original = service.create(caller, activeTemplateId, patient, null, Map.of("bp", "120/80"), CONTEXT);
            entityManager.persist(new EFormDocs(original.getId(), 9102, EFormDocs.DOCTYPE_LAB, PROVIDER_NO));
            entityManager.persist(new PatientLabRouting(9102, "HL7", patient));
            entityManager.flush();

            var revised = service.revise(caller, original.getId(), null, Map.of("bp", "124/82"), CONTEXT);
            entityManager.flush();
            assertThat(eFormDocsDao.findByFdidIdDocType(revised.getId(), EFormDocs.DOCTYPE_LAB))
                    .extracting(EFormDocs::getLabType)
                    .containsExactly("HL7");
        }

        @Test
        @DisplayName("should copy routed lab attachments and repoint only current owning eForm and consultation links on revision")
        void shouldCarryAttachmentsAndRepointLinks_whenRevisingInstance() {
            EFormData created = service.create(caller, activeTemplateId, patient, null, Map.of("bp", "120/80"), CONTEXT);
            EFormData currentParentForm = service.create(caller, activeTemplateId, patient, "CurrentParent", Map.of(), CONTEXT);
            EFormData retiredParentForm = service.create(caller, activeTemplateId, patient, "RetiredParent", Map.of(), CONTEXT);

            ConsultationRequest consult = new ConsultationRequest();
            consult.setDemographicId(patient);
            consult.setProviderNo(PROVIDER_NO);
            consult.setReferralDate(new Date());
            consult.setServiceId(1);
            consult.setStatus("1");
            entityManager.persist(consult);

            entityManager.persist(new PatientLabRouting(9101, "HL7", patient));
            entityManager.flush();

            EFormDocs attachedLab = new EFormDocs(created.getId(), 9101, EFormDocs.DOCTYPE_LAB, PROVIDER_NO);
            attachedLab.setLabType("HL7");
            eFormDocsDao.persist(attachedLab);

            ConsultDocs consultLink = new ConsultDocs(consult.getId(), created.getId(), ConsultDocs.DOCTYPE_EFORM, PROVIDER_NO);
            consultDocsDao.persist(consultLink);
            var response = new ConsultationResponse();
            response.setDemographicNo(patient);
            response.setProviderNo(PROVIDER_NO);
            entityManager.persist(response);
            entityManager.flush();
            var active = new ConsultResponseDoc(response.getId(), created.getId(), ConsultResponseDoc.DOCTYPE_EFORM, PROVIDER_NO);
            var removed = new ConsultResponseDoc(response.getId(), created.getId(), ConsultResponseDoc.DOCTYPE_EFORM, PROVIDER_NO);
            removed.setDeleted(ConsultResponseDoc.DELETED);
            var document = new ConsultResponseDoc(response.getId(), created.getId(), "D", PROVIDER_NO);
            consultResponseDocDao.persist(active);
            consultResponseDocDao.persist(removed);
            consultResponseDocDao.persist(document);

            EFormDocs currentParentLink = new EFormDocs(currentParentForm.getId(), created.getId(), EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(currentParentLink);

            EFormDocs retiredParentLink = new EFormDocs(retiredParentForm.getId(), created.getId(), EFormDocs.DOCTYPE_EFORM, PROVIDER_NO);
            eFormDocsDao.persist(retiredParentLink);
            service.delete(caller, retiredParentForm.getId());
            entityManager.flush();
            entityManager.clear();

            EFormData revised = service.revise(caller, created.getId(), null, Map.of("bp", "124/82"), CONTEXT);
            entityManager.flush();
            entityManager.clear();

            assertThat(consultResponseDocDao.find(active.getId()).getDocumentNo()).isEqualTo(revised.getId());
            assertThat(consultResponseDocDao.find(removed.getId()).getDocumentNo()).isEqualTo(created.getId());
            assertThat(consultResponseDocDao.find(document.getId()).getDocumentNo()).isEqualTo(created.getId());
            List<EFormDocs> revisedLabs = eFormDocsDao.findByFdid(revised.getId());
            assertThat(revisedLabs).singleElement().satisfies(lab -> {
                assertThat(lab.getDocumentNo()).isEqualTo(9101);
                assertThat(lab.getDocType()).isEqualTo(EFormDocs.DOCTYPE_LAB);
                assertThat(lab.getLabType()).isEqualTo("HL7");
            });
            assertThat(eFormDocsDao.findByFdid(created.getId())).hasSize(1);
            assertThat(consultDocsDao.findByRequestIdDocType(consult.getId(), ConsultDocs.DOCTYPE_EFORM))
                    .extracting(ConsultDocs::getDocumentNo).containsExactly(revised.getId());
            assertThat(eFormDocsDao.findByFdidIdDocType(currentParentForm.getId(), EFormDocs.DOCTYPE_EFORM))
                    .extracting(EFormDocs::getDocumentNo).containsExactly(revised.getId());
            // Retired parent eForm keeps its historical attachment pointing at the original child row.
            assertThat(eFormDocsDao.findByFdidIdDocType(retiredParentForm.getId(), EFormDocs.DOCTYPE_EFORM))
                    .extracting(EFormDocs::getDocumentNo).containsExactly(created.getId());

            EFormData latest = service.revise(caller, revised.getId(), null, Map.of("bp", "115/75"), CONTEXT);
            entityManager.flush();
            entityManager.clear();
            assertThat(eFormDataDao.restoreDeleted(retiredParentForm.getId())).isTrue();
            entityManager.flush();
            entityManager.clear();
            assertThat(eFormDataDao.find(retiredParentForm.getId()).isCurrent()).isTrue();
            assertThat(eFormDocsDao.findByFdidIdDocType(retiredParentForm.getId(), EFormDocs.DOCTYPE_EFORM))
                    .extracting(EFormDocs::getDocumentNo).containsExactly(latest.getId());
            assertThat(eFormDataDao.restoreDeleted(retiredParentForm.getId())).isTrue();
        }

        @Test
        void shouldKeepTheOrdinaryCopyVisible_whenLatestOnlyWasEnabledAfterBothSaves() {
            var original = service.create(caller, activeTemplateId, patient, "First", Map.of("bp", "110/70"), CONTEXT);
            var newer = service.create(caller, activeTemplateId, patient, "Second", Map.of("bp", "120/80"), CONTEXT);
            eFormDao.find(activeTemplateId).setShowLatestFormOnly(true);
            entityManager.flush();
            entityManager.clear();

            var revised = service.revise(caller, original.getId(), null, Map.of("bp", "115/75"), CONTEXT);
            entityManager.flush();
            entityManager.clear();

            assertThat(eFormDataDao.find(original.getId()).getReplacedByFdid()).isEqualTo(revised.getId());
            assertThat(eFormDataDao.find(newer.getId()).isCurrent()).isTrue();
            assertThat(eFormDataDao.find(newer.getId()).isShowLatestFormOnly()).isFalse();
            assertThat(eFormDataDao.isLatestShowLatestFormOnlyPatientForm(revised.getId())).isTrue();
        }

        @Test
        @DisplayName("should refuse revising an older current row of a latest-only template while allowing the newest row")
        void shouldRefuseOlderRowAsSuperseded_whenLatestOnlyTemplateHasNewerCurrentRow() {
            int latestOnlyFid = persistTemplate("FAKE-LatestOnlyTemplate", true);
            EFormData older = service.create(caller, latestOnlyFid, patient, "First", Map.of("bp", "110/70"), CONTEXT);
            EFormData newer = service.create(caller, latestOnlyFid, patient, "Second", Map.of("bp", "120/80"), CONTEXT);
            entityManager.flush();
            entityManager.clear();

            Map<String, String> values = Map.of("bp", "115/75");
            assertThatThrownBy(() -> service.revise(caller, older.getId(), null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.SUPERSEDED);

            EFormData revisedNewest = service.revise(caller, newer.getId(), null, values, CONTEXT);
            entityManager.flush();
            entityManager.clear();

            assertThat(eFormDataDao.find(older.getId()).isCurrent()).isTrue();
            assertThat(eFormDataDao.find(newer.getId()).isCurrent()).isFalse();
            assertThat(eFormDataDao.find(revisedNewest.getId()).isCurrent()).isTrue();
        }
    }

    @Nested
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("Spring transactional rollback")
    class TransactionalRollback {

        private void removeCommittedForm(int patient, int templateId) {
            if (patient > 0) {
                entityManager.createNativeQuery("DELETE FROM EFormDocs WHERE fdid IN (SELECT fdid FROM eform_data WHERE demographic_no = :demo)")
                        .setParameter("demo", patient).executeUpdate();
                entityManager.createNativeQuery("DELETE FROM eform_values WHERE demographic_no = :demo")
                        .setParameter("demo", patient).executeUpdate();
                entityManager.createNativeQuery("DELETE FROM eform_data WHERE demographic_no = :demo")
                        .setParameter("demo", patient).executeUpdate();
                entityManager.createNativeQuery("DELETE FROM log WHERE demographic_no = :demo")
                        .setParameter("demo", patient).executeUpdate();
            }
            if (templateId > 0) {
                entityManager.createNativeQuery("DELETE FROM eform WHERE fid = :fid")
                        .setParameter("fid", templateId).executeUpdate();
            }
            if (patient > 0) {
                entityManager.createNativeQuery("DELETE FROM demographic WHERE demographic_no = :demo")
                        .setParameter("demo", patient).executeUpdate();
            }
        }

        @Test
        void shouldRestoreCurrentInstance_whenUpdateOrDeleteAuditFails() {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            int[] ids = tx.execute(status -> new int[] {
                    persistPatient("FAKE-Audit", "FAKE-Patient"), persistTemplate("FAKE-Audit", false)});
            int patient = ids[0];
            try {
                LoggedInInfo caller = buildCaller();
                EFormInstanceService service = buildTransactionalService(patient);
                int original = service.create(caller, ids[1], patient, "Initial", Map.of("bp", "122/78"), CONTEXT).getId();
                try (var audit = mockStatic(LogAction.class)) {
                    // Let the replacement ADD complete. Fail only after the old row has been retired.
                    for (String action : List.of(LogConst.UPDATE, LogConst.DELETE)) {
                        audit.when(() -> LogAction.addLogStrict(eq(caller), eq(action), anyString(), anyString(),
                                anyString(), any())).thenThrow(new IllegalStateException("audit failed"));
                    }
                    assertThatThrownBy(() -> service.revise(caller, original, null, Map.of("bp", "118/74"), CONTEXT))
                            .isInstanceOf(IllegalStateException.class).hasMessage("audit failed");
                    assertThatThrownBy(() -> service.delete(caller, original))
                            .isInstanceOf(IllegalStateException.class).hasMessage("audit failed");
                }
                tx.executeWithoutResult(status -> assertThat(eFormDataDao.findByDemographicIdAndFormId(patient, ids[1]))
                        .singleElement().satisfies(row -> {
                            assertThat(row.getId()).isEqualTo(original);
                            assertThat(row.isCurrent()).isTrue();
                            assertThat(row.getReplacedByFdid()).isNull();
                        }));
            } finally {
                tx.executeWithoutResult(status -> removeCommittedForm(patient, ids[1]));
            }
        }

        @Test
        void shouldKeepTheSuccessorLink_whenABrowserDeleteFollowsACommittedRevision() {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            int[] ids = tx.execute(status -> new int[] {
                    persistPatient("FAKE-StaleDelete", "FAKE-Patient"), persistTemplate("FAKE-StaleDelete", false)});
            int patient = ids[0];
            try {
                LoggedInInfo caller = buildCaller();
                EFormInstanceService service = buildTransactionalService(patient);
                EFormData created = service.create(caller, ids[1], patient, "Initial", Map.of("bp", "122/78"), CONTEXT);
                EFormData listed = eFormDataDao.find(created.getId());
                assertThat(listed.isCurrent()).isTrue();
                assertThat(listed.getReplacedByFdid()).isNull();

                EFormData revision = service.revise(caller, listed.getId(), "Revised", Map.of("bp", "118/74"), CONTEXT);

                assertThat(eFormDataDao.retireCurrent(listed.getId())).isFalse();
                assertThat(eFormDataDao.find(listed.getId()).getReplacedByFdid()).isEqualTo(revision.getId());
                assertThat(eFormDataDao.restoreDeleted(listed.getId())).isFalse();
                assertThat(eFormDataDao.find(listed.getId()).isCurrent()).isFalse();
                assertThat(eFormDataDao.find(revision.getId()).isCurrent()).isTrue();
                assertThat(eFormDataDao.retireCurrent(revision.getId())).isTrue();
                assertThat(eFormDataDao.retireCurrent(revision.getId())).isFalse();
                assertThat(eFormDataDao.restoreDeleted(revision.getId())).isTrue();
            } finally {
                tx.executeWithoutResult(status -> removeCommittedForm(patient, ids[1]));
            }
        }

        @Test
        @DisplayName("should persist, read back, revise with implicit select clear, and retire an instance")
        void shouldRoundTripLifecycle_againstDatabase() {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            int[] ids = tx.execute(status -> new int[] {
                    persistPatient("FAKE-Lifecycle", "FAKE-Patient"), persistTemplate("FAKE-Lifecycle", false)});
            int patient = ids[0];
            int activeTemplateId = ids[1];
            try {
                LoggedInInfo caller = buildCaller();
                EFormInstanceService service = buildTransactionalService(patient);
                EFormData created = service.create(caller, activeTemplateId, patient, "Initial",
                        Map.of("bp", "122/78", "status", "", "smoker", ""), CONTEXT);

                // A read's strict audit must commit before the response, even when the caller rolls back.
                EFormInstanceService.Instance readAfterCreate = tx.execute(status -> {
                    status.setRollbackOnly();
                    return service.get(caller, created.getId());
                });
                tx.executeWithoutResult(status -> assertThat(entityManager.createQuery(
                        "select l.contentId from OscarLog l where l.demographicId=:patient and l.action='read' and l.content='eform'",
                        String.class).setParameter("patient", patient).getResultList())
                        .containsExactly(created.getId().toString()));
                assertThat(readAfterCreate.data().isCurrent()).isTrue();
                assertThat(readAfterCreate.data().getSubject()).isEqualTo("Initial");
                assertThat(readAfterCreate.values())
                        .containsEntry("bp", "122/78")
                        .containsEntry("status", "")
                        .containsEntry("smoker", "")
                        .doesNotContainKey("note");

                // Sending GET's values back keeps both cleared fields cleared and replaces bp.
                Map<String, String> revisionValues = new LinkedHashMap<>(readAfterCreate.values());
                revisionValues.put("bp", "118/74");
                EFormData revised = service.revise(caller, created.getId(), "Revised", revisionValues, CONTEXT);

                assertThat(revised.getId()).isNotEqualTo(created.getId());
                assertThat(eFormDataDao.find(created.getId()).isCurrent()).isFalse();
                assertThat(eFormDataDao.find(revised.getId()).isCurrent()).isTrue();
                assertThat(Jsoup.parse(revised.getFormData()).select("select[name=status] option[selected]"))
                        .extracting(option -> option.attr("value")).containsExactly("");
                assertThat(eFormValueDao.findByFormDataId(revised.getId()))
                        .extracting(v -> v.getVarName() + "=" + v.getVarValue())
                        .containsExactly("bp=118/74");

                service.delete(caller, revised.getId());

                assertThat(eFormDataDao.find(revised.getId()).isCurrent()).isFalse();
                assertThat(service.get(caller, revised.getId()).data().isCurrent()).isFalse();

                // A chart restore may undo DELETE but must never fork the revision chain.
                assertThat(eFormDataDao.find(created.getId()).getReplacedByFdid()).isEqualTo(revised.getId());
                assertThat(eFormDataDao.restoreDeleted(created.getId())).isFalse();
                assertThat(eFormDataDao.restoreDeleted(revised.getId())).isTrue();
                assertThat(eFormDataDao.find(created.getId()).isCurrent()).isFalse();
                assertThat(eFormDataDao.find(revised.getId()).isCurrent()).isTrue();
            } finally {
                tx.executeWithoutResult(status -> removeCommittedForm(patient, activeTemplateId));
            }
        }

        private enum LabLink {
            REMATCHED, IMPORTED_WITHOUT_ROUTE, IMPORTED_WITH_MULTIPLE_SOURCES, IMPORTED_THEN_ROUTING_CHANGED
        }

        @ParameterizedTest
        @EnumSource(LabLink.class)
        @DisplayName("should roll back the entire revision and audit when the attached lab cannot be verified")
        void shouldRollBackRevisionAndAudit_whenLabCannotBeCarriedForward(LabLink link) {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            LoggedInInfo caller = buildCaller();

            int[] fixtureIds = new int[4]; // [patient, otherPatient, templateId, createdId]
            int labNo = 9202;
            try {
                // Commit prerequisite fixtures in their own transaction.
                tx.executeWithoutResult(status -> {
                    fixtureIds[0] = persistPatient("FAKE-Rollback", "FAKE-PatientOne");
                    fixtureIds[1] = persistPatient("FAKE-Rollback", "FAKE-PatientTwo");
                    fixtureIds[2] = persistTemplate("FAKE-RollbackTemplate", false);
                });

                EFormInstanceService service = buildTransactionalService(fixtureIds[0], fixtureIds[1]);

                // Commit the initial instance via the Spring-proxied service.
                EFormData created = service.create(caller, fixtureIds[2], fixtureIds[0], "Initial",
                        Map.of("bp", "120/80"), CONTEXT);
                fixtureIds[3] = created.getId();

                tx.executeWithoutResult(status -> {
                    eFormDocsDao.persist(new EFormDocs(fixtureIds[3], fixtureIds[3], EFormDocs.DOCTYPE_DOC, PROVIDER_NO));
                    EFormDocs attachedLab = new EFormDocs(fixtureIds[3], labNo, EFormDocs.DOCTYPE_LAB, PROVIDER_NO);
                    if (link == LabLink.REMATCHED) {
                        PatientLabRouting routing = new PatientLabRouting(labNo, "HL7", fixtureIds[0]);
                        entityManager.persist(routing);
                        entityManager.flush();
                        attachedLab.setLabType("HL7");
                        eFormDocsDao.persist(attachedLab);
                        entityManager.flush();
                        routing.setDemographicNo(fixtureIds[1]);
                    } else {
                        // The OSCAR copy marks the link explicitly. A later route
                        // cannot qualify this result as a native legacy attachment.
                        attachedLab.setLabType("UNRESOLVED");
                        entityManager.persist(attachedLab);
                        if (link != LabLink.IMPORTED_WITHOUT_ROUTE) {
                            entityManager.persist(new PatientLabRouting(labNo, "HL7", fixtureIds[0]));
                            var other = new PatientLabRouting(labNo, "MDS", fixtureIds[0]);
                            entityManager.persist(other);
                            if (link == LabLink.IMPORTED_THEN_ROUTING_CHANGED) {
                                entityManager.flush();
                                entityManager.remove(other);
                            }
                        }
                    }
                    entityManager.flush();
                });

                // Run revise outside any test-managed transaction so EFormInstanceService's @Transactional
                // boundary owns the commit/rollback.
                Map<String, String> values = Map.of("bp", "130/85");
                assertThatThrownBy(() -> service.revise(caller, fixtureIds[3], "RolledBack", values, CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason())
                        .isEqualTo(Reason.ATTACHMENT_UNAVAILABLE);

                // Verify committed database state in a fresh read transaction: nothing from the failed revision survived.
                tx.executeWithoutResult(status -> {
                    EFormData original = eFormDataDao.find(fixtureIds[3]);
                    assertThat(original).isNotNull();
                    assertThat(original.isCurrent()).isTrue();
                    assertThat(original.getReplacedByFdid()).isNull();
                    assertThat(original.getSubject()).isEqualTo("Initial");

                    assertThat(entityManager.createQuery(
                            "select e.id from EFormData e where e.demographicId = :patient and e.formId = :form", Integer.class)
                            .setParameter("patient", fixtureIds[0]).setParameter("form", fixtureIds[2]).getResultList())
                            .containsExactly(fixtureIds[3]);

                    assertThat(eFormValueDao.findByFormDataId(fixtureIds[3]))
                            .extracting(v -> v.getVarName() + "=" + v.getVarValue())
                            .containsExactly("bp=120/80");

                    Number totalValues = (Number) entityManager
                            .createNativeQuery("SELECT COUNT(*) FROM eform_values WHERE demographic_no = :demo")
                            .setParameter("demo", fixtureIds[0])
                            .getSingleResult();
                    assertThat(totalValues.longValue()).isEqualTo(1L);

                    assertThat(eFormDocsDao.findByFdid(fixtureIds[3])).hasSize(2);
                    assertThat(entityManager.createQuery("select x.fdid from EFormDocs x where "
                                    + "(x.docType=:doc and x.documentNo=:document) or (x.docType=:lab and x.documentNo=:labNo)", Integer.class)
                            .setParameter("doc", EFormDocs.DOCTYPE_DOC).setParameter("document", fixtureIds[3])
                            .setParameter("lab", EFormDocs.DOCTYPE_LAB).setParameter("labNo", labNo).getResultList())
                            .containsExactly(fixtureIds[3], fixtureIds[3]);

                    assertThat(entityManager.createNativeQuery(
                            "SELECT contentId FROM log WHERE demographic_no = :demo AND action = 'add' AND content = 'eform'",
                            String.class).setParameter("demo", fixtureIds[0]).getResultList())
                            .containsExactly(String.valueOf(fixtureIds[3]));

                    Number updateAudits = (Number) entityManager
                            .createNativeQuery("SELECT COUNT(*) FROM log WHERE demographic_no = :demo AND action = 'update' AND content = 'eform'")
                            .setParameter("demo", fixtureIds[0])
                            .getSingleResult();
                    assertThat(updateAudits.longValue()).isZero();
                });
            } finally {
                // Clean up committed rows so no state leaks to other tests sharing the H2 database.
                tx.executeWithoutResult(status -> {
                    entityManager.createNativeQuery("DELETE FROM patientLabRouting WHERE lab_no = :labNo "
                                    + "AND demographic_no IN (:owner, :other)")
                            .setParameter("labNo", labNo).setParameter("owner", fixtureIds[0])
                            .setParameter("other", fixtureIds[1]).executeUpdate();
                    removeCommittedForm(fixtureIds[0], fixtureIds[2]);
                    if (fixtureIds[1] > 0) {
                        entityManager.createNativeQuery("DELETE FROM demographic WHERE demographic_no = :demo")
                                .setParameter("demo", fixtureIds[1]).executeUpdate();
                    }
                });
            }
        }

        /**
         * The revision checks its message recipients, then the send reads them again. Between the
         * two reads another session deactivates one recipient and commits. The real Messenger send
         * then writes nothing, so the colleague who is still active gets no message either, and the
         * revision is refused and rolled back: the original stays current with its attachment, and
         * the database holds nothing the revision wrote, including the add audit written before the
         * send. Before the all-or-nothing send, the message went to the colleague alone and the
         * revision was filed.
         */
        @Test
        @DisplayName("should roll back a revision whose message recipient another session deactivates before the send")
        void shouldRollBackTheRevisionAndSendNothing_whenARecipientIsDeactivatedBeforeTheSend() {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            TransactionTemplate otherSession = new TransactionTemplate(transactionManager);
            otherSession.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            int[] ids = new int[2]; // [patient, templateId]
            try {
                tx.executeWithoutResult(status -> {
                    ids[0] = persistPatient("FAKE-Message", "FAKE-Patient");
                    ids[1] = persistTemplate("FAKE-MessageTemplate", false, MESSAGE_TEMPLATE_HTML);
                    persistActiveProvider(RECIPIENT);
                    persistActiveProvider(COLLEAGUE);
                });
                LoggedInInfo caller = buildCaller();
                SecurityInfoManager security = grantedPermissions(ids[0]);
                when(security.hasPrivilege(any(LoggedInInfo.class), eq("_msg"), anyString(), nullable(String.class)))
                        .thenReturn(true);
                EFormInstanceService service = buildTransactionalService(security);
                MessengerGroupManager contacts = messengerContacts(security);
                MessagingManager messaging = messaging(security, contacts);

                AtomicBoolean deactivateBeforeSend = new AtomicBoolean();
                List<Integer> sent = new ArrayList<>();
                Answer<Integer> send = call -> {
                    if (deactivateBeforeSend.get()) {
                        // The revision's recipient check has already read both providers as active.
                        otherSession.executeWithoutResult(status -> setProviderStatus(RECIPIENT, "0"));
                    }
                    LoggedInInfo sender = call.getArgument(0);
                    MessengerSystemMessage message = call.getArgument(1);
                    Integer messageId = "sendSystemMessage".equals(call.getMethod().getName())
                            ? messaging.sendSystemMessage(sender, message)
                            : messaging.sendSystemMessageToEveryRecipient(sender, message);
                    sent.add(messageId);
                    return messageId;
                };
                // The ordinary send is wired the same way: a strict save that used it would file the
                // revision and message the colleague alone. The assertions below show it is not used.
                MessagingManager sends = mock(MessagingManager.class);
                when(sends.sendSystemMessageToEveryRecipient(any(), any())).thenAnswer(send);
                when(sends.sendSystemMessage(any(), any())).thenAnswer(send);

                try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class, invocation ->
                        isBeanLookup(invocation, MessagingManager.class) ? sends
                                : isBeanLookup(invocation, MessengerGroupManager.class) ? contacts
                                : invocation.callRealMethod())) {
                    int original = service.create(caller, ids[1], ids[0], "Initial", Map.of("bp", "120/80"), CONTEXT)
                            .getId();
                    tx.executeWithoutResult(status -> {
                        assertThat(messagesTo(RECIPIENT)).containsExactly(MESSAGE_SUBJECT);
                        assertThat(messagesTo(COLLEAGUE)).containsExactly(MESSAGE_SUBJECT);
                        // A filed revision copies the original's attachments; a refused one must not.
                        eFormDocsDao.persist(new EFormDocs(original, ATTACHED_DOCUMENT, EFormDocs.DOCTYPE_DOC,
                                PROVIDER_NO));
                    });

                    deactivateBeforeSend.set(true);
                    assertThatThrownBy(() -> service.revise(caller, original, "Revised", Map.of("bp", "130/85"), CONTEXT))
                            .isInstanceOf(EFormInstanceException.class)
                            .extracting(e -> ((EFormInstanceException) e).getReason())
                            .isEqualTo(Reason.CHART_WRITE_FAILED);

                    // The create's send wrote a message; the revision's send reached the real
                    // Messenger code and wrote nothing.
                    assertThat(sent).hasSize(2);
                    assertThat(sent.get(0)).isNotNull();
                    assertThat(sent.get(1)).isNull();
                    verify(sends, never()).sendSystemMessage(any(), any());

                    tx.executeWithoutResult(status -> {
                        EFormData kept = eFormDataDao.find(original);
                        assertThat(kept.isCurrent()).isTrue();
                        assertThat(kept.getReplacedByFdid()).isNull();
                        assertThat(kept.getSubject()).isEqualTo("Initial");
                        assertThat(eFormDataDao.findByDemographicIdAndFormId(ids[0], ids[1]))
                                .extracting(EFormData::getId).containsExactly(original);
                        assertThat(eFormValueDao.findByFormDataId(original))
                                .extracting(v -> v.getVarName() + "=" + v.getVarValue())
                                .containsExactly("bp=120/80");
                        Number values = (Number) entityManager
                                .createNativeQuery("SELECT COUNT(*) FROM eform_values WHERE demographic_no = :demo")
                                .setParameter("demo", ids[0]).getSingleResult();
                        assertThat(values.longValue()).isEqualTo(1L);

                        // Only the create's message: the colleague who stayed active got nothing new.
                        assertThat(messagesTo(RECIPIENT)).containsExactly(MESSAGE_SUBJECT);
                        assertThat(messagesTo(COLLEAGUE)).containsExactly(MESSAGE_SUBJECT);
                        assertThat(entityManager.createQuery(
                                        "select count(m) from MessageTbl m where m.subject = :subject", Long.class)
                                .setParameter("subject", MESSAGE_SUBJECT).getSingleResult()).isEqualTo(1L);

                        Number updateAudits = (Number) entityManager
                                .createNativeQuery("SELECT COUNT(*) FROM log WHERE demographic_no = :demo"
                                        + " AND action = 'update' AND content = 'eform'")
                                .setParameter("demo", ids[0]).getSingleResult();
                        assertThat(updateAudits.longValue()).isZero();
                        // The revision's row wrote its add audit before the send; that went with it.
                        assertThat(entityManager.createNativeQuery("SELECT contentId FROM log WHERE demographic_no = :demo"
                                        + " AND action = 'add' AND content = 'eform'", String.class)
                                .setParameter("demo", ids[0]).getResultList())
                                .containsExactly(String.valueOf(original));

                        // The attachment stays with the original, and no form took a copy of it.
                        assertThat(entityManager.createQuery("select d.fdid from EFormDocs d"
                                        + " where d.documentNo = :document and d.docType = :type", Integer.class)
                                .setParameter("document", ATTACHED_DOCUMENT).setParameter("type", EFormDocs.DOCTYPE_DOC)
                                .getResultList()).containsExactly(original);

                        // The other session's commit stands: the rollback is the revision's alone.
                        assertThat(entityManager.createNativeQuery(
                                        "SELECT status FROM provider WHERE provider_no = :provider")
                                .setParameter("provider", RECIPIENT).getSingleResult()).hasToString("0");
                    });
                }
            } finally {
                tx.executeWithoutResult(status -> {
                    entityManager.createQuery("delete from MessageList l where l.providerNo in :providers")
                            .setParameter("providers", List.of(RECIPIENT, COLLEAGUE)).executeUpdate();
                    entityManager.createQuery("delete from MessageTbl m where m.subject = :subject")
                            .setParameter("subject", MESSAGE_SUBJECT).executeUpdate();
                    entityManager.createNativeQuery("DELETE FROM provider WHERE provider_no IN (:recipient, :colleague)")
                            .setParameter("recipient", RECIPIENT).setParameter("colleague", COLLEAGUE).executeUpdate();
                    removeCommittedForm(ids[0], ids[1]);
                });
            }
        }

        private void persistActiveProvider(String providerNo) {
            entityManager.createNativeQuery("INSERT INTO provider (provider_no, first_name, last_name, provider_type,"
                            + " sex, ohip_no, specialty, status, lastUpdateUser, lastUpdateDate)"
                            + " VALUES (:provider, 'FAKE', 'Recipient', 'doctor', 'F', '', '', '1', :user, CURRENT_TIMESTAMP)")
                    .setParameter("provider", providerNo).setParameter("user", PROVIDER_NO).executeUpdate();
        }

        private void setProviderStatus(String providerNo, String status) {
            entityManager.createNativeQuery("UPDATE provider SET status = :status WHERE provider_no = :provider")
                    .setParameter("status", status).setParameter("provider", providerNo).executeUpdate();
        }

        private List<String> messagesTo(String providerNo) {
            return entityManager.createQuery("select m.subject from MessageTbl m, MessageList l"
                            + " where l.message = m.id and l.providerNo = :provider order by m.id", String.class)
                    .setParameter("provider", providerNo).getResultList();
        }

        /** The send's recipient lookup, built from the real DAOs as the application wires it. */
        private MessengerGroupManager messengerContacts(SecurityInfoManager security) {
            ProviderManager2 providers = new ProviderManager2();
            ReflectionTestUtils.setField(providers, "providerDao", getBean(ProviderDao.class));
            MessengerGroupManager contacts = new MessengerGroupManager();
            ReflectionTestUtils.setField(contacts, "securityInfoManager", security);
            ReflectionTestUtils.setField(contacts, "providerManager", providers);
            ReflectionTestUtils.setField(contacts, "providerDao", getBean(ProviderDao.class));
            ReflectionTestUtils.setField(contacts, "groupMembersDao", getBean(GroupMembersDao.class));
            ReflectionTestUtils.setField(contacts, "groupsDao", getBean(GroupsDao.class));
            ReflectionTestUtils.setField(contacts, "oscarCommLocationsDao", getBean(OscarCommLocationsDao.class));
            return contacts;
        }

        /** The real Messenger send, writing through the test database's message DAOs. */
        private MessagingManagerImpl messaging(SecurityInfoManager security, MessengerGroupManager contacts) {
            MessagingManagerImpl messaging = new MessagingManagerImpl();
            ReflectionTestUtils.setField(messaging, "securityInfoManager", security);
            ReflectionTestUtils.setField(messaging, "messageListDao", getBean(MessageListDao.class));
            ReflectionTestUtils.setField(messaging, "messageTblDao", getBean(MessageTblDao.class));
            ReflectionTestUtils.setField(messaging, "oscarCommLocationsDao", getBean(OscarCommLocationsDao.class));
            ReflectionTestUtils.setField(messaging, "messengerDemographicManager", mock(MessengerDemographicManager.class));
            ReflectionTestUtils.setField(messaging, "messageDeliveryService", new MessageDeliveryService(contacts,
                    getBean(OscarCommLocationsDao.class), getBean(MessageTblDao.class), getBean(MessageListDao.class)));
            return messaging;
        }

        private static boolean isBeanLookup(InvocationOnMock invocation, Class<?> type) {
            return "getBean".equals(invocation.getMethod().getName())
                    && invocation.getArguments().length == 1
                    && invocation.getArguments()[0] == type;
        }
    }
}
