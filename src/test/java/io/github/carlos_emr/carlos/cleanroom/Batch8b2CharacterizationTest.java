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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.administration.GstReport;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentDataCompositeKey;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil;
import io.github.carlos_emr.carlos.form.model.FormRourke2017Constants;
import io.github.carlos_emr.carlos.form.model.FormRourke2020Constants;
import io.github.carlos_emr.carlos.form.model.FormValuePK;
import io.github.carlos_emr.carlos.form.pageUtil.tagLib.FormRourkeDiscussionRadioSelect;
import io.github.carlos_emr.carlos.managers.NoteManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.TagSupport;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.io.StringWriter;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Pure black-box characterization tests for Option B Batch 8b2 external contracts:
 * {@link GstReport}, {@link FormRourkeDiscussionRadioSelect}, {@link FormValuePK},
 * {@link FormRourke2017Constants}, {@link FormRourke2020Constants},
 * {@link EReferAttachment}, {@link EReferAttachmentData}, {@link EReferAttachmentDataCompositeKey},
 * {@link EReferAttachmentDao}, {@link OceanEReferralAttachmentUtil}, {@code encounter/eRefer},
 * {@link NoteManager}, and classpath {@code diabetesQueensFlowsheet.xml}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 BC GST, Rourke, Ocean eReferral, NoteManager, and flowsheet characterization")
class Batch8b2CharacterizationTest extends CarlosUnitTestBase {

    private static final String EREFER_ACTION = "encounter/eRefer";
    private static final String DIABETES_QUEENS_FLOWSHEET =
            "/oscar/encounter/oscarMeasurements/flowsheets/diabetesQueensFlowsheet.xml";

    @Test
    void shouldInstantiateGstReport_viaNoArgConstructor() {
        GstReport report = new GstReport();
        assertThat(report).isNotNull();
    }

    @Test
    void shouldRenderOwaspEncodedRadioCellsAcrossModes_inFormRourkeDiscussionRadioSelect() {
        FormRourkeDiscussionRadioSelect tag = new FormRourkeDiscussionRadioSelect();
        assertThat(tag).isInstanceOf(TagSupport.class);

        // 1. Both optional options enabled + checked state + XSS payload in sectionName and property
        StringWriter allOptionsBuf = new StringWriter();
        PageContext pageContext = mock(PageContext.class);
        when(pageContext.getOut()).thenReturn(new StringWriterJspWriter(allOptionsBuf));

        Properties props = new Properties();
        String section = "p1_feed\"'><script>alert(1)</script>";
        props.setProperty(section + "Ok", "checked\" onmouseover=\"alert(1)");
        props.setProperty(section + "No", "true");

        tag.setPageContext(pageContext);
        tag.setSectionName(section);
        tag.setFormProperties(props);
        tag.setShowNoOption(Boolean.TRUE);
        tag.setShowNotDiscussedOption(Boolean.TRUE);

        int rc = tag.doStartTag();
        String html = allOptionsBuf.toString();

        assertThat(rc).isEqualTo(TagSupport.SKIP_BODY);
        assertThat(html).contains("type=\"radio\"");
        assertThat(html).contains("Ok\"");
        assertThat(html).contains("OkConcerns\"");
        assertThat(html).contains("No\"");
        assertThat(html).contains("NotDiscussed\"");
        assertThat(html).contains("checked=\"checked\"");
        assertThat(html).doesNotContain("<script>");
        assertThat(html).doesNotContain("onmouseover=");

        // 2. Optional options explicitly disabled (false) omits No and NotDiscussed inputs
        StringWriter hiddenOptionsBuf = new StringWriter();
        when(pageContext.getOut()).thenReturn(new StringWriterJspWriter(hiddenOptionsBuf));
        Properties plainProps = new Properties();
        tag.setSectionName("p1_sleep");
        tag.setFormProperties(plainProps);
        tag.setShowNoOption(Boolean.FALSE);
        tag.setShowNotDiscussedOption(Boolean.FALSE);

        assertThat(tag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        String hiddenHtml = hiddenOptionsBuf.toString();
        assertThat(hiddenHtml).contains("id=\"p1_sleepOk\"", "id=\"p1_sleepOkConcerns\"");
        assertThat(hiddenHtml).doesNotContain("id=\"p1_sleepNo\"", "id=\"p1_sleepNotDiscussed\"");

        // 3. Optional options null emits spacer cells without No/NotDiscussed radio inputs
        StringWriter nullOptionsBuf = new StringWriter();
        when(pageContext.getOut()).thenReturn(new StringWriterJspWriter(nullOptionsBuf));
        tag.setSectionName("p1_safety");
        tag.setFormProperties(plainProps);
        tag.setShowNoOption(null);
        tag.setShowNotDiscussedOption(null);

        assertThat(tag.doStartTag()).isEqualTo(TagSupport.SKIP_BODY);
        String nullHtml = nullOptionsBuf.toString();
        assertThat(nullHtml).contains("id=\"p1_safetyOk\"", "id=\"p1_safetyOkConcerns\"", "&nbsp;");
        assertThat(nullHtml).doesNotContain("id=\"p1_safetyNo\"", "id=\"p1_safetyNotDiscussed\"");
    }

    @Test
    void shouldSatisfyValueEqualityHashCodeAndMutators_inFormValuePK() {
        FormValuePK key1 = new FormValuePK("formRourke2020", 10, "p1_breastFeeding");
        FormValuePK key2 = new FormValuePK("formRourke2020", 10, "p1_breastFeeding");
        FormValuePK differentField = new FormValuePK("formRourke2020", 10, "p1_formulaFeeding");
        FormValuePK emptyKey = new FormValuePK();

        assertThat(key1).isInstanceOf(Serializable.class);
        assertThat(key1.getFieldName()).isEqualTo("p1_breastFeeding");
        assertThat(key1).isEqualTo(key2);
        assertThat(key1.hashCode()).isEqualTo(key2.hashCode());
        assertThat(key1).isNotEqualTo(differentField);
        assertThat(key1).isNotEqualTo(null);
        assertThat(key1).isNotEqualTo("formRourke2020");
        assertThat(emptyKey).isNotEqualTo(key1);

        key2.setFormId(11);
        assertThat(key1).isNotEqualTo(key2);
        key2.setFormId(10);
        assertThat(key1).isEqualTo(key2);

        key2.setFormName("formRourke2017");
        assertThat(key1).isNotEqualTo(key2);
    }

    @Test
    void shouldExposeNonEmptyBooleanFieldNamesAndRequiredSuffixes_inRourkeConstants() {
        assertThat(FormRourke2017Constants.BOOLEAN_FIELD_NAMES)
                .isNotEmpty()
                .allSatisfy(name -> assertThat(name).isNotBlank());
        assertThat(FormRourke2020Constants.BOOLEAN_FIELD_NAMES)
                .isNotEmpty()
                .allSatisfy(name -> assertThat(name).isNotBlank());

        assertThat(FormRourke2017Constants.BOOLEAN_FIELD_SUFFIXES)
                .contains("", "Ok", "OkConcerns", "No", "NotDiscussed");
        assertThat(FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES)
                .contains("", "Ok", "OkConcerns", "No", "NotDiscussed");
    }

    @Test
    void shouldExposeTierBContracts_forEReferAttachmentEntitiesAndDao() {
        EReferAttachment attachment = new EReferAttachment();
        assertThat(attachment.getId()).isNull();
        assertThat(attachment.getDemographicNo()).isNull();
        attachment.setArchived(true);
        attachment.getAttachments();

        EReferAttachmentData data = new EReferAttachmentData();
        assertThat(data.getLabId()).isNull();
        assertThat(data.getLabType()).isNull();
        assertThat(data.getId()).isNotNull();

        EReferAttachmentDataCompositeKey ck1 = new EReferAttachmentDataCompositeKey();
        EReferAttachmentDataCompositeKey ck2 = new EReferAttachmentDataCompositeKey();
        assertThat(ck1).isInstanceOf(Serializable.class);
        assertThat(ck1).isEqualTo(ck2);
        assertThat(ck1.hashCode()).isEqualTo(ck2.hashCode());
        assertThat(ck1).isNotEqualTo(null);
        assertThat(ck1).isNotEqualTo("not-a-key");

        EReferAttachmentDao dao = mock(EReferAttachmentDao.class);
        assertThat(dao).isInstanceOf(AbstractDao.class);
        Date expiry = new Date();
        when(dao.getRecentByDemographic(123, expiry)).thenReturn(attachment);
        when(dao.lockRecentByDemographic(123, expiry)).thenReturn(attachment);
        assertThat(dao.getRecentByDemographic(123, expiry)).isSameAs(attachment);
        assertThat(dao.lockRecentByDemographic(123, expiry)).isSameAs(attachment);
    }

    @Test
    void shouldScopeDetachToDemographicAndQueueAttachment_inOceanEReferralAttachmentUtil() {
        EReferAttachmentDataDaoImpl dataDao = mock(EReferAttachmentDataDaoImpl.class);
        EReferAttachmentDao attachmentDao = mock(EReferAttachmentDao.class);
        registerMock(EReferAttachmentDataDao.class, dataDao);
        registerMock(EReferAttachmentDataDaoImpl.class, dataDao);
        registerMock(EReferAttachmentDao.class, attachmentDao);

        EReferAttachmentData existingRow = new EReferAttachmentData();
        when(dataDao.getRecentByDocumentId(eq(555), eq("D"), eq(123), any(Date.class)))
                .thenReturn(existingRow);
        OceanEReferralAttachmentUtil.detachOceanEReferralConsult("555", 123, "D");
        verify(dataDao).getRecentByDocumentId(eq(555), eq("D"), eq(123), any(Date.class));
        verify(dataDao).removeFromPendingQueue(existingRow);

        when(dataDao.getRecentByDocumentId(eq(556), eq("D"), eq(123), any(Date.class)))
                .thenReturn(null);
        OceanEReferralAttachmentUtil.detachOceanEReferralConsult("556", 123, "D");
        verify(dataDao).getRecentByDocumentId(eq(556), eq("D"), eq(123), any(Date.class));
        verify(dataDao, never()).removeFromPendingQueue(isNull());

        OceanEReferralAttachmentUtil.attachOceanEReferralConsult("555", 123, "D");
        assertThat(mockingDetails(attachmentDao).getInvocations()).isNotEmpty();
    }

    @Test
    void shouldResolveAndEnforcePostAndPrivilegeGates_onMappedEReferAction() throws Exception {
        assertThat(StrutsActionDispatchTestHarness.resolveActionClass("struts-encounter.xml", EREFER_ACTION))
                .isPresent()
                .get()
                .asString()
                .isNotBlank();

        Class<?> actionType = StrutsActionDispatchTestHarness.resolveActionType("struts-encounter.xml", EREFER_ACTION);
        SecurityInfoManager securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        DocumentAttachmentManager documentAttachmentManager = createAndRegisterMock(DocumentAttachmentManager.class);
        EReferAttachmentDao eReferAttachmentDao = createAndRegisterMock(EReferAttachmentDao.class);
        EReferAttachmentDataDao eReferAttachmentDataDao = createAndRegisterMock(EReferAttachmentDataDao.class);
        AttachmentOwnershipService ownershipService = createAndRegisterMock(AttachmentOwnershipService.class);

        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.registerBean(SecurityInfoManager.class, () -> securityInfoManager);
            ctx.registerBean(DocumentAttachmentManager.class, () -> documentAttachmentManager);
            ctx.registerBean(EReferAttachmentDao.class, () -> eReferAttachmentDao);
            ctx.registerBean(EReferAttachmentDataDao.class, () -> eReferAttachmentDataDao);
            ctx.registerBean(AttachmentOwnershipService.class, () -> ownershipService);
            ctx.registerBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class));
            ctx.register(actionType);
            ctx.refresh();

            // 1. Non-POST rejected with 405 + Allow: POST before privilege checks
            MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/" + EREFER_ACTION);
            MockHttpServletResponse getResp = new MockHttpServletResponse();
            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(getReq);
                struts.when(ServletActionContext::getResponse).thenReturn(getResp);
                Object action = ctx.getBean(actionType);
                assertThat(action).isInstanceOf(ActionSupport.class);
                assertThat(((ActionSupport) action).execute()).isEqualTo(ActionSupport.NONE);
                assertThat(getResp.getStatus()).isEqualTo(405);
                assertThat(getResp.getHeader("Allow")).isEqualTo("POST");
                verifyNoInteractions(securityInfoManager);
            }

            // 2. POST without _con write throws SecurityException
            MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/" + EREFER_ACTION);
            MockHttpServletResponse postResp = new MockHttpServletResponse();
            LoggedInInfo actor = mock(LoggedInInfo.class);
            LoggedInInfo.setLoggedInInfoIntoSession(postReq.getSession(), actor);
            when(securityInfoManager.hasPrivilege(eq(actor), eq("_con"), eq(SecurityInfoManager.WRITE), isNull()))
                    .thenReturn(false);
            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(postReq);
                struts.when(ServletActionContext::getResponse).thenReturn(postResp);
                Object action = ctx.getBean(actionType);
                assertThatThrownBy(((ActionSupport) action)::execute).isInstanceOf(SecurityException.class);
            }
        }
    }

    @Test
    void shouldReturnConvertedActiveCppNotes_inNoteManager() {
        registerMock(CaseManagementNoteLinkDAO.class, mock(CaseManagementNoteLinkDAO.class));
        registerMock(ProgramProviderDAO.class, mock(ProgramProviderDAO.class));
        registerMock(ProgramAccessDAO.class, mock(ProgramAccessDAO.class));
        registerMock(RoleProgramAccessDAO.class, mock(RoleProgramAccessDAO.class));

        CaseManagementManager caseManagementManager = mock(CaseManagementManager.class);
        CaseManagementNoteDAO caseManagementNoteDAO = mock(CaseManagementNoteDAO.class);
        IssueDAO issueDAO = mock(IssueDAO.class);

        Issue oMedsIssue = new Issue();
        oMedsIssue.setId(42L);
        oMedsIssue.setCode("OMeds");
        oMedsIssue.setDescription("Other Medications");
        oMedsIssue.setRole("doctor");
        oMedsIssue.setType(Issue.SYSTEM);

        CaseManagementIssue cmIssue = new CaseManagementIssue();
        cmIssue.setId(42L);
        cmIssue.setDemographic_no(1001);
        cmIssue.setIssue(oMedsIssue);
        cmIssue.setIssue_id(42L);
        cmIssue.setType("doctor");

        CaseManagementNote cmNote = new CaseManagementNote();
        cmNote.setId(100L);
        cmNote.setSigned(true);
        cmNote.setRevision("1");
        cmNote.setObservation_date(new Date());
        cmNote.setUpdate_date(new Date());
        cmNote.setProviderNo("999998");
        cmNote.setDemographic_no("1001");
        cmNote.setNote("FAKE active CPP medication entry");
        cmNote.setLocked(false);
        cmNote.setPosition(1);
        cmNote.setAppointmentNo(0);
        cmNote.setIssues(Set.of(cmIssue));

        CaseManagementNoteExt ext = new CaseManagementNoteExt();
        ext.setId(1100L);
        ext.setNoteId(100L);
        ext.setKeyVal(CaseManagementNoteExt.PROBLEMDESC);
        ext.setValue("FAKE medication description");

        when(issueDAO.findIssueByCode(any(String[].class))).thenReturn(List.of(oMedsIssue));
        when(caseManagementNoteDAO.getActiveNotesByDemographic(eq("1001"), eq(new String[] {"42"})))
                .thenReturn(List.of(cmNote));
        when(caseManagementManager.getExtByNote(100L)).thenReturn(List.of(ext));

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            ctx.registerBean(CaseManagementManager.class, () -> caseManagementManager);
            ctx.registerBean(CaseManagementNoteDAO.class, () -> caseManagementNoteDAO);
            ctx.registerBean(IssueDAO.class, () -> issueDAO);
            ctx.register(NoteManager.class);
            ctx.refresh();

            NoteManager noteManager = ctx.getBean(NoteManager.class);
            List<NoteTo1> notes = noteManager.getActiveCppNotes(loggedInInfo, 1001, new String[] {"OMeds"});

            assertThat(notes).hasSize(1);
            NoteTo1 converted = notes.get(0);
            assertThat(converted.getNoteId()).isEqualTo(100);
            assertThat(converted.getIsSigned()).isTrue();
            assertThat(converted.getNote()).isEqualTo("FAKE active CPP medication entry");
            assertThat(converted.isCpp()).isTrue();
            assertThat(converted.getSummaryCode()).contains("OMeds");
            assertThat(converted.getNoteExt()).isNotNull();
            assertThat(converted.getNoteExt().getProblemDesc()).isEqualTo("FAKE medication description");
        }
    }

    @Test
    void shouldParseDiabetesQueensFlowsheetFromClasspath_withRequiredClinicalItemsAndNeuroExam() throws Exception {
        XmlElement root;
        try (InputStream in = Batch8b2CharacterizationTest.class.getResourceAsStream(DIABETES_QUEENS_FLOWSHEET)) {
            assertThat(in).as("diabetesQueensFlowsheet.xml must be on the classpath").isNotNull();
            XmlDocument doc = XmlUtils.createSecureXmlTreeParser().parse(in);
            root = doc.getRootElement();
        }

        assertThat(root.getName()).isEqualTo("flowsheet");
        assertThat(root.getAttributeValue("name")).isEqualTo("diab3");
        assertThat(root.getAttributeValue("ds_rules")).isEqualTo("diab.drl");

        Set<String> itemCodes = new LinkedHashSet<>();
        XmlElement ftls = null;
        XmlElement nrtf = null;
        for (XmlElement item : root.getDescendants("item", XmlNamespace.NONE)) {
            String code = item.getAttributeValue("measurement_type");
            if (code != null) {
                itemCodes.add(code);
                if ("FTLS".equals(code)) {
                    ftls = item;
                } else if ("NRTF".equals(code)) {
                    nrtf = item;
                }
            }
        }

        assertThat(itemCodes).contains("A1C", "BP", "BMI", "LDL", "TCHD", "ACR", "HYPE", "FTLS", "NRTF");
        assertThat(ftls).isNotNull();
        assertThat(ftls.getAttributeValue("display_name")).isEqualTo("Neurological exam: 10g monofilament");
        assertThat(ftls.getAttributeValue("guideline")).doesNotContainIgnoringCase("tuning fork");

        assertThat(nrtf).isNotNull();
        assertThat(nrtf.getAttributeValue("display_name")).isEqualTo("Neurological exam: 128Hz tuning fork D1");
        assertThat(nrtf.getAttributeValue("value_name")).isEqualTo("Normal");

        XmlElement nrtfDefinition = root.getChildren("measurement").stream()
                .filter(m -> "NRTF".equals(m.getAttributeValue("type")))
                .findFirst()
                .orElse(null);
        assertThat(nrtfDefinition).isNotNull();
        assertThat(nrtfDefinition.getAttributeValue("typeDisplayName"))
                .isEqualTo("Neurological exam: 128Hz tuning fork D1");
        assertThat(nrtfDefinition.getChild("validationRule")).isNotNull();
    }

    /** Minimal {@link JspWriter} capturing tag output in memory without servlet container bootstrapping. */
    private static final class StringWriterJspWriter extends JspWriter {

        private final StringWriter delegate;

        private StringWriterJspWriter(StringWriter delegate) {
            super(DEFAULT_BUFFER, true);
            this.delegate = delegate;
        }

        @Override
        public void newLine() {
            delegate.write('\n');
        }

        @Override
        public void print(boolean b) {
            delegate.write(String.valueOf(b));
        }

        @Override
        public void print(char c) {
            delegate.write(c);
        }

        @Override
        public void print(int i) {
            delegate.write(String.valueOf(i));
        }

        @Override
        public void print(long l) {
            delegate.write(String.valueOf(l));
        }

        @Override
        public void print(float f) {
            delegate.write(String.valueOf(f));
        }

        @Override
        public void print(double d) {
            delegate.write(String.valueOf(d));
        }

        @Override
        public void print(char[] s) {
            delegate.write(s, 0, s.length);
        }

        @Override
        public void print(String s) {
            delegate.write(s == null ? "null" : s);
        }

        @Override
        public void print(Object obj) {
            delegate.write(String.valueOf(obj));
        }

        @Override
        public void println() {
            newLine();
        }

        @Override
        public void println(boolean x) {
            print(x);
            newLine();
        }

        @Override
        public void println(char x) {
            print(x);
            newLine();
        }

        @Override
        public void println(int x) {
            print(x);
            newLine();
        }

        @Override
        public void println(long x) {
            print(x);
            newLine();
        }

        @Override
        public void println(float x) {
            print(x);
            newLine();
        }

        @Override
        public void println(double x) {
            print(x);
            newLine();
        }

        @Override
        public void println(char[] x) {
            print(x);
            newLine();
        }

        @Override
        public void println(String x) {
            print(x);
            newLine();
        }

        @Override
        public void println(Object x) {
            print(x);
            newLine();
        }

        @Override
        public void clear() {
            delegate.getBuffer().setLength(0);
        }

        @Override
        public void clearBuffer() {
            delegate.getBuffer().setLength(0);
        }

        @Override
        public void flush() {
            delegate.flush();
        }

        @Override
        public void close() throws IOException {
            delegate.close();
        }

        @Override
        public int getRemaining() {
            return DEFAULT_BUFFER;
        }

        @Override
        public void write(char[] cbuf, int off, int len) {
            delegate.write(cbuf, off, len);
        }
    }
}
