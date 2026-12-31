/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.common.EChartNoteEntry;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.impl.DefaultNoteService;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayNonNote;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.TimelineInvoice;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.encounter.data.EctFormData.PatientForm;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Timestamp;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Exercises the released selector, including its two callers' different pagination contracts. */
class DefaultNoteServiceTimelineUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 101;
    private static final String PROVIDER = "timeline-provider";
    private static final Date TIE = Timestamp.valueOf("2026-01-01 10:00:00");
    private final DefaultNoteService service = new DefaultNoteService();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final CaseManagementNoteDAO notes = mock(CaseManagementNoteDAO.class);
    private final CaseManagementManager manager = mock(CaseManagementManager.class);
    private final CaseManagementIssueNotesDao issues = mock(CaseManagementIssueNotesDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final BillingONCHeader1Dao billing = mock(BillingONCHeader1Dao.class);
    private final GroupNoteDao groups = mock(GroupNoteDao.class);
    private final io.github.carlos_emr.carlos.managers.SecurityInfoManager security =
            mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
    private final io.github.carlos_emr.carlos.PMmodule.model.SecUserRole readerRole =
            new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
    private final NoteSelectionCriteria criteria = new NoteSelectionCriteria();
    private final List<Map<String, Object>> metadata = new ArrayList<>();
    private final Map<Long, CaseManagementNote> bodies = new LinkedHashMap<>();
    private final ArrayList<HashMap<String, ? extends Object>> eforms = new ArrayList<>();
    private final List<PatientForm> forms = new ArrayList<>();
    private String province = "BC";
    private boolean programs;

    @BeforeEach
    void configureSelector() {
        criteria.setDemographicId(PATIENT);
        criteria.setUserRole("doctor");
        criteria.setUserName(PROVIDER);
        criteria.setProgramId("1");
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(manager.filterNotes1(eq(user), anyCollection(), eq("1"))).thenAnswer(call -> {
            Collection<EChartNoteEntry> entries = call.getArgument(1);
            return entries.stream().filter(entry -> entry.getProgramId() != 99).toList();
        });
        when(notes.getRawNoteInfoMapByDemographic("101")).thenReturn(metadata);
        when(notes.getNotes(anyList())).thenAnswer(call -> {
            List<Long> ids = call.getArgument(0);
            return new ArrayList<>(ids.stream().map(bodies::get).toList());
        });
        when(notes.getTimelineEditorNames(anyList())).thenAnswer(call -> {
            Map<Long, List<String>> result = new HashMap<>();
            for (var selected : call.<List<CaseManagementNote>>getArgument(0)) result.put(selected.getId(), List.of());
            return result;
        });
        ReflectionTestUtils.setField(service, "caseManagementNoteDao", notes);
        ReflectionTestUtils.setField(service, "groupNoteDao", groups);
        ReflectionTestUtils.setField(service, "securityInfoManager", security);
        when(security.hasPrivilege(user, "_form", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(user, "_eform", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(user, "_billing", "r", "101")).thenReturn(true);
        // The real lookup, because it refuses a number that is not positive.
        var storedRoles = mock(jakarta.persistence.EntityManager.class);
        var roleDao = new io.github.carlos_emr.carlos.daos.security.SecroleDaoImpl();
        ReflectionTestUtils.setField(roleDao, "entityManager", storedRoles);
        var roles = new io.github.carlos_emr.carlos.services.security.RolesManagerImpl();
        roles.setSecroleDao(roleDao);
        var reader = mock(io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao.class);
        ReflectionTestUtils.setField(service, "rolesManager", roles);
        ReflectionTestUtils.setField(service, "secUserRoleDao", reader);
        readerRole.setRoleName("doctor");
        readerRole.setActive(true);
        var reporter = new io.github.carlos_emr.carlos.model.security.Secrole();
        reporter.setRoleName("doctor");
        when(storedRoles.find(io.github.carlos_emr.carlos.model.security.Secrole.class, 1L)).thenReturn(reporter);
        when(reader.getUserRoles(PROVIDER)).thenReturn(List.of(readerRole));
        when(manager.filterNotes(eq(user), eq(PROVIDER), anyCollection(), eq("1")))
                .thenAnswer(call -> new ArrayList<>(call.<Collection<CaseManagementNote>>getArgument(2)));
        ReflectionTestUtils.setField(service, "caseManagementManager", manager);
        ReflectionTestUtils.setField(service, "billingONCHeader1Dao", billing);
        ReflectionTestUtils.setField(service, "cmeIssueNotesDao", issues);
        registerMock(ProviderDao.class, providers);
        registerMock(CaseManagementIssueNotesDao.class, issues);
        registerMock(BillingONCHeader1Dao.class, billing);
    }

    private NoteSelectionResult select() {
        var config = mock(CarlosProperties.class);
        when(config.getProperty("billregion", "")).thenReturn(province);
        when(config.isProgramsEnabled()).thenReturn(programs);
        try (var settings = mockStatic(CarlosProperties.class); var patientForms = mockStatic(EctFormData.class);
                var eformData = mockStatic(EFormUtil.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(config);
            patientForms.when(() -> EctFormData.getGroupedPatientFormsFromAllTables(user, PATIENT))
                    .thenAnswer(call -> new ArrayList<>(forms));
            eformData.when(() -> EFormUtil.listPatientEFormsNoData(user, "101"))
                    .thenAnswer(call -> new ArrayList<>(eforms));
            return service.findNotes(user, criteria);
        }
    }

    private CaseManagementNote addLocal(int id, String uuid, Date observed, String provider, int program) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", (long) id);
        row.put("uuid", uuid);
        row.put("observation_date", observed);
        row.put("providerNo", provider);
        row.put("program_no", String.valueOf(program));
        row.put("reporter_caisi_role", "1");
        metadata.add(row);
        var body = new CaseManagementNote();
        body.setId((long) id);
        body.setUuid(uuid);
        body.setProviderNo(provider);
        body.setReporter_caisi_role("1");
        body.setNote("Synthetic note " + id);
        body.setObservation_date(observed);
        body.setDemographic_no("101");
        bodies.put((long) id, body);
        return body;
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 19, 20, 21, 40})
    void shouldReturnTheExpectedIdsAndContinuation_forBothPaginationCallers(int size) {
        var allIds = IntStream.rangeClosed(1, size).boxed().toList();
        allIds.forEach(id -> addLocal(id, "uuid-" + id, new Date(id), PROVIDER, 1));
        for (int offset : List.of(0, 20, 40, 60)) {
            criteria.setFirstResult(offset);
            criteria.setSliceFromEndOfList(true);
            var chart = select();
            int end = Math.max(0, size - offset);
            assertThat(chart.getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactlyElementsOf(allIds.subList(Math.max(0, end - 20), end));
            assertThat(chart.isMoreNotes()).isEqualTo(offset > 0);
            criteria.setSliceFromEndOfList(false);
            var rest = select();
            assertThat(rest.getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactlyElementsOf(allIds.subList(Math.min(offset, size), Math.min(offset + 20, size)));
            assertThat(rest.isMoreNotes()).isEqualTo(size - offset >= 20);
        }
    }

    @Test
    void shouldChooseLatestRowsBeforeAccessFiltering_andKeepIndependentLegacyNotes() {
        addLocal(9, "hidden-revision", TIE, PROVIDER, 99);
        addLocal(8, "hidden-revision", TIE, PROVIDER, 1);
        addLocal(7, null, TIE, PROVIDER, 1).setSigned(true);
        addLocal(6, null, TIE, PROVIDER, 1).setSigned(true);
        addLocal(5, "other", null, "other-provider", 1).setSigned(true);
        var result = select();
        assertThat(result.getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(7, 6, 5);
        assertThat(result.getNotes()).extracting(NoteDisplay::isEditable).containsExactly(true, true, false);
        assertThat(result.getNotes()).extracting(NoteDisplay::getNote).containsExactly("Synthetic note 7", "Synthetic note 6", "Synthetic note 5");
        verify(notes).getNotes(List.of(7L, 6L, 5L));
    }

    @Test
    void shouldPageAndLoadAllIndependentLegacyNotesOnce_whenDatesAreTied() {
        addLocal(9, null, TIE, PROVIDER, 1);
        addLocal(8, "", TIE, PROVIDER, 1);
        addLocal(7, "   ", TIE, PROVIDER, 1);
        addLocal(6, "", TIE, PROVIDER, 99);
        addLocal(5, "   ", TIE, PROVIDER, 1);
        addLocal(4, null, TIE, PROVIDER, 1);
        addLocal(3, "", TIE, PROVIDER, 1);
        addLocal(2, "revision", TIE, PROVIDER, 1);
        addLocal(1, "revision", TIE, PROVIDER, 1);

        criteria.setSliceFromEndOfList(true);
        criteria.setMaxResults(3);
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(4, 3, 2);
        criteria.setFirstResult(3);
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(8, 7, 5);
        criteria.setMaxResults(1_000_000);
        assertThat(select().getNotes()).extracting(NoteDisplay::getNote)
                .containsExactly("Synthetic note 9", "Synthetic note 8", "Synthetic note 7", "Synthetic note 5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"same", "reverse", "shuffled"})
    void shouldReadLocalBodiesOnlyLinearly_whenLoadingAllNotes(String order) {
        var ids = IntStream.rangeClosed(1, 289).boxed().toList();
        ids.forEach(id -> addLocal(id, null, TIE, PROVIDER, 1));
        criteria.setMaxResults(1_000_000);
        var rows = new ArrayList<>(bodies.values());
        if ("reverse".equals(order)) Collections.reverse(rows);
        if ("shuffled".equals(order)) Collections.shuffle(rows, new Random(7698));

        // A read-only DAO result also catches any attempt to shift the remaining rows on each match.
        var loaded = new AbstractList<CaseManagementNote>() {
            int reads;

            @Override
            public CaseManagementNote get(int index) {
                reads++;
                return rows.get(index);
            }

            @Override
            public int size() {
                return rows.size();
            }
        };
        when(notes.getNotes(anyList())).thenReturn(loaded);

        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactlyElementsOf(ids);
        // One pass each for the editor stub, editor assignment and indexing.
        assertThat(loaded.reads).isLessThanOrEqualTo(3 * ids.size());
    }

    @Test
    void shouldConsumeLocalBodiesInDaoOrder_whenAnIdOccursMoreThanOnce() {
        var first = addLocal(7, null, TIE, PROVIDER, 1);
        var middle = addLocal(8, null, TIE, PROVIDER, 1);
        var last = addLocal(7, null, TIE, "other-provider", 1);
        last.setNote("Second occurrence");
        last.setSigned(true);
        when(notes.getNotes(List.of(7L, 8L, 7L))).thenReturn(List.of(middle, first, last));

        var result = select().getNotes();

        assertThat(result).extracting(NoteDisplay::getNoteId).containsExactly(7, 8, 7);
        assertThat(result).extracting(NoteDisplay::getNote)
                .containsExactly("Synthetic note 7", "Synthetic note 8", "Second occurrence");
        assertThat(result).extracting(NoteDisplay::isEditable).containsExactly(true, true, false);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void shouldFailThePageWithoutReusingABody_whenLocalRowsAreMissing(int returned) {
        var body = addLocal(7, null, TIE, PROVIDER, 1);
        addLocal(7, null, TIE, PROVIDER, 1);
        when(notes.getNotes(List.of(7L, 7L))).thenReturn(List.of(body).subList(0, returned));

        assertThatThrownBy(this::select).isInstanceOf(IllegalStateException.class)
                .hasMessage("Missing body for a selected local note");
    }

    @Test
    void shouldKeepEachGroupLinkSeparate_whenALocalNoteHasTheSameId() {
        var shared = addLocal(7, "group", TIE, PROVIDER, 1);
        shared.setNote("Shared body");
        var editor = new Provider();
        editor.setLastName("Shared");
        editor.setFirstName("Author");
        shared.setEditors(List.of(editor));
        when(notes.getTimelineEditorNames(anyList())).thenReturn(Map.of(7L, List.of("Local, Author")));
        shareIntoTheChart(7, 7);
        var local = addLocal(7, "local", TIE, PROVIDER, 1);
        when(notes.getNotes(List.of(7L))).thenReturn(List.of(shared)).thenReturn(List.of(local));
        when(notes.getSupersededNoteIds(List.of(7L, 7L))).thenReturn(Set.of(7L));

        var result = select().getNotes();

        assertThat(result).extracting(NoteDisplay::getNote).containsExactly("Synthetic note 7", "Shared body", "Shared body");
        assertThat(result).extracting(NoteDisplay::isGroupNote).containsExactly(false, true, true);
        assertThat(result.getFirst().getEditorNames()).containsExactly("Local, Author");
        assertThat(result.get(1).getEditorNames()).containsExactly("Shared, Author");
        assertThat(result.get(2).getEditorNames()).containsExactly("Shared, Author");
        assertThat(result).extracting(NoteDisplay::isReadOnly).containsExactly(false, true, true);
        assertThat(result).extracting(NoteDisplay::hasNewerRevision).containsExactly(false, true, true);
        assertThat(result).extracting(NoteDisplay::getLocation).containsExactly("local", "707", "707");
    }

    @Test
    void shouldRetainSourceIdentityAndOrder_forTiesAcrossNotesFormsAndOntarioInvoices() {
        addLocal(7, "local", TIE, PROVIDER, 1);
        var eform = new HashMap<String, Object>();
        eform.putAll(Map.of("fdid", "7", "formDate", "2026-01-01", "formTime", "10:00:00",
                "formName", "Synthetic form", "formSubject", "Synthetic visit", "providerNo", PROVIDER));
        eforms.add(eform);
        forms.add(new PatientForm("BPMH", 7, PATIENT, null, new Timestamp(TIE.getTime())));
        var invoice = mock(BillingONCHeader1.class);
        when(invoice.getId()).thenReturn(7);
        when(billing.getInvoicesMeta(PATIENT)).thenReturn(List.of(Map.of("id", 7, "billingDate", "2026-01-01",
                "billing_time", "10:00:00", "provider_no", PROVIDER)));
        when(billing.getTimelineInvoices(PATIENT, List.of(7))).thenReturn(List.of(new TimelineInvoice(invoice, null, null)));
        var bc = select().getNotes();
        assertThat(bc).extracting(NoteDisplay::getNoteId).containsExactly(7, 7, 7);
        assertThat(bc.get(0).getNote()).isEqualTo("Synthetic note 7");
        assertThat(bc.get(1).isEformData()).isTrue();
        assertThat(bc.get(1).getProviderName()).isEmpty();
        assertThat(bc.get(2).isEncounterForm()).isTrue();
        verify(billing, never()).getInvoicesMeta(PATIENT);
        province = "ON";
        when(providers.getProvider(PROVIDER)).thenReturn(new Provider(PROVIDER, "Form", "doctor", "", "", "Sam"));
        forms.set(0, new PatientForm("BPMH", 7, PATIENT, new Timestamp(TIE.getTime()), null));
        var on = select().getNotes();
        assertThat(on).extracting(NoteDisplay::getNoteId).containsExactly(7, 7, 7, 7);
        assertThat(on.get(1).getProviderName()).isEqualTo("Form, Sam");
        assertThat(on.get(1).getProviderNo()).isEqualTo(PROVIDER);
        assertThat(on.get(3).isInvoice()).isTrue();
        assertThat(((NoteDisplayNonNote) on.get(3)).getLinkInfo()).contains("billing_no=7");
    }

    private static Map<String, Object> invoiceMeta(int id) {
        return Map.of("id", id, "billingDate", "2026-01-01", "billing_time", "10:00:00", "provider_no", PROVIDER);
    }

    private static BillingONCHeader1 header(int id, String biller, String creator) {
        var header = new BillingONCHeader1();
        ReflectionTestUtils.setField(header, "id", id);
        header.setProviderNo(biller);
        header.setCreator(creator);
        header.setBillingDate(TIE);
        header.setBillingTime(TIE);
        return header;
    }

    @ParameterizedTest
    @ValueSource(ints = {20, 100, 501})
    void shouldBatchOnlySelectedInvoices_whenHeadersArriveInReverseOrder(int limit) {
        province = "ON";
        criteria.setMaxResults(limit);
        criteria.setFirstResult(1);
        when(billing.getInvoicesMeta(PATIENT)).thenReturn(IntStream.rangeClosed(1, 503)
                .mapToObj(DefaultNoteServiceTimelineUnitTest::invoiceMeta).toList());
        var biller = new Provider("0", "Zero", "doctor", "", "", "Pat");
        when(billing.getTimelineInvoices(eq(PATIENT), anyList())).thenAnswer(call ->
                call.<List<Integer>>getArgument(1).reversed().stream().map(id -> {
                    String no = id.toString();
                    var author = new Provider(no, "Writer", "doctor", "", "", no);
                    return new TimelineInvoice(header(id, "0", no), biller, author);
                }).toList());
        when(billing.findActiveItemsByInvoiceNos(anyList())).thenAnswer(call ->
                call.<List<Integer>>getArgument(0).stream().map(id -> {
                    var item = new BillingONItem();
                    item.setCh1Id(id);
                    item.setServiceCode("A" + id);
                    return item;
                }).toList());

        var page = select().getNotes();
        var ids = IntStream.rangeClosed(503 - limit, 502).boxed().toList();
        assertThat(page).extracting(NoteDisplay::getNoteId).containsExactlyElementsOf(ids);
        for (var row : page) {
            assertThat(row.getNote()).isEqualTo("A" + row.getNoteId() + " billed by Writer, " + row.getNoteId() + " for Zero, Pat");
            assertThat(row.getProviderNo()).isEqualTo(row.getNoteId().toString());
        }
        verify(billing).getInvoicesMeta(PATIENT);
        for (int start = 0; start < limit; start += 500) {
            var batch = ids.subList(start, Math.min(start + 500, limit));
            verify(billing).getTimelineInvoices(PATIENT, batch);
            verify(billing).findActiveItemsByInvoiceNos(batch);
        }
        verifyNoMoreInteractions(billing);
        verifyNoInteractions(providers);
    }

    @Test
    void shouldPreserveCreatorFallbacksAndServiceOrder_onMixedGroupChart() {
        province = "ON";
        addLocal(11, "shared", TIE, PROVIDER, 1);
        shareIntoTheChart(11);
        var biller = new Provider("ABC", "Lee", "doctor", "", "", "Sam");
        var sameName = new Provider("DEF", "LEE", "doctor", "", "", "Sam");
        when(billing.getInvoicesMeta(PATIENT)).thenReturn(IntStream.rangeClosed(1, 4)
                .mapToObj(DefaultNoteServiceTimelineUnitTest::invoiceMeta).toList());
        when(billing.getTimelineInvoices(PATIENT, List.of(1, 2, 3, 4))).thenReturn(List.of(
                new TimelineInvoice(header(1, "ABC", "def "), biller, sameName),
                new TimelineInvoice(header(2, "abc ", ""), biller, null),
                new TimelineInvoice(header(3, "ABC", "lost"), biller, null),
                new TimelineInvoice(header(4, "", null), null, null)));
        var first = new BillingONItem();
        first.setCh1Id(1);
        first.setServiceCode("Z123A");
        var second = new BillingONItem();
        second.setCh1Id(1);
        second.setServiceCode("A001A");
        when(billing.findActiveItemsByInvoiceNos(List.of(1, 2, 3, 4))).thenReturn(List.of(first, second));

        var page = select().getNotes();
        assertThat(page).extracting(NoteDisplay::getNoteId).containsExactly(11, 1, 2, 3, 4);
        assertThat(page.getFirst().isGroupNote()).isTrue();
        assertThat(page.getFirst().isReadOnly()).isTrue();
        var invoices = page.subList(1, 5);
        assertThat(invoices).extracting(NoteDisplay::getNote).containsExactly("Z123A; A001A billed by LEE, Sam",
                " billed by Not Set for Lee, Sam", " billed by Not Set for Lee, Sam", " billed by Not Set");
        assertThat(invoices).extracting(NoteDisplay::getProviderNo).containsExactly("def ", "abc ", "", "");
        assertThat(invoices).extracting(NoteDisplay::getProviderName).containsExactly("LEE, Sam", "Lee, Sam", "", "");
        assertThat(invoices.getFirst().getObservationDate()).isEqualTo(TIE);
    }

    @Test
    void shouldMatchSingleInvoiceDisplay_whenOnlyTheCreatorResolvesAndTimeIsMissing() {
        var author = new Provider("42", "Lee", "doctor", "", "", "Sam");
        var invoice = header(7, "gone", "42");
        ReflectionTestUtils.setField(invoice, "billingTime", null);
        when(providers.getProvider("42")).thenReturn(author);

        var single = new NoteDisplayNonNote(invoice);
        var prepared = new NoteDisplayNonNote(invoice, List.of(), null, author);
        assertThat(prepared.getNote()).isEqualTo(single.getNote()).isEqualTo(" billed by Lee, Sam for Not Set");
        assertThat(prepared.getObservationDate()).isEqualTo(invoice.getBillingDate());
        assertThat(prepared.getProviderNo()).isEqualTo(single.getProviderNo()).isEqualTo("42");

        var unassigned = new NoteDisplayNonNote(header(8, "", null));
        assertThat(unassigned.getNote()).isEqualTo(" billed by Not Set");
        assertThat(unassigned.getProviderNo()).isEmpty();
        verify(providers).getProvider("gone");
        verify(providers).getProvider("42");
        verifyNoMoreInteractions(providers);
    }

    @Test
    void shouldRejectShortPage_whenSelectedInvoiceIsNoLongerVisible() {
        province = "ON";
        when(billing.getInvoicesMeta(PATIENT)).thenReturn(List.of(invoiceMeta(7)));
        assertThatThrownBy(this::select).isInstanceOf(IllegalStateException.class)
                .hasMessage("Missing header for a selected invoice");
        verify(billing, never()).findActiveItemsByInvoiceNos(anyList());
    }

    @Test
    void shouldSkipInvoicesAndEforms_whenModuleAccessIsRefused() {
        province = "ON";
        when(security.hasPrivilege(user, "_eform", "r", "101")).thenReturn(false);
        when(security.hasPrivilege(user, "_billing", "r", "101")).thenReturn(false);
        when(security.hasPrivilege(user, "_form", "r", "101")).thenReturn(false);
        forms.add(null);
        eforms.add(new HashMap<>());
        assertThat(select().getNotes()).isEmpty();
        verify(billing, never()).getInvoicesMeta(PATIENT);
        verifyNoInteractions(billing, providers);
    }

    @Test
    void shouldRecheckGroupAccessAndKeepTheSharedNoteReadOnly_onEveryRequest() {
        programs = true;
        var local = addLocal(11, "shared", TIE, PROVIDER, 1);
        metadata.clear();
        local.setDemographic_no("707");
        var sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        var link = new GroupNoteLink();
        link.setNoteId(11);
        link.setDemographicNo(PATIENT);
        link.setActive(true);
        link.setCreated(TIE);
        when(groups.findLinksByDemographic(PATIENT)).thenReturn(List.of(link));
        var result = select().getNotes();
        assertThat(result).hasSize(1);
        assertThat(result.get(0).isGroupNote()).isTrue();
        assertThat(result.get(0).isReadOnly()).isTrue();
        assertThat(result.get(0).getLocation()).isEqualTo("707");
        readerRole.setActive(false);
        assertThat(select().getNotes()).isEmpty();
        readerRole.setActive(true);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(false);
        assertThat(select().getNotes()).isEmpty();
    }

    /** Links notes of patient 707 to the chart under test and switches the clinic's group notes on. */
    private void shareIntoTheChart(int... noteIds) {
        var sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        var links = new ArrayList<GroupNoteLink>();
        for (int noteId : noteIds) {
            bodies.get((long) noteId).setDemographic_no("707");
            metadata.removeIf(row -> row.get("id").equals((long) noteId));
            var link = new GroupNoteLink();
            link.setNoteId(noteId);
            link.setDemographicNo(PATIENT);
            link.setActive(true);
            link.setCreated(TIE);
            links.add(link);
        }
        when(groups.findLinksByDemographic(PATIENT)).thenReturn(links);
    }

    @Test
    void shouldMarkOnlyTheGroupNoteThatWasSavedAgain_asHavingANewerVersion() {
        addLocal(5, "own", new Date(TIE.getTime() - 1000), PROVIDER, 1);
        addLocal(11, "saved again", TIE, PROVIDER, 1);
        addLocal(12, "still current", TIE, PROVIDER, 1);
        shareIntoTheChart(11, 12);
        when(notes.getSupersededNoteIds(anyCollection())).thenAnswer(call ->
                call.<Collection<Long>>getArgument(0).contains(11L) ? Set.of(11L) : Set.of());

        assertThat(select().getNotes()).filteredOn(NoteDisplay::hasNewerRevision)
                .extracting(NoteDisplay::getNoteId).containsExactly(11);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "1", "9"})
    void shouldListTheGroupNoteWithThePatientsOwnNotes_whateverItsReporterRoleWhileProgramsAreOff(String reporterRole) {
        addLocal(5, "own", new Date(TIE.getTime() - 1000), PROVIDER, 1);
        addLocal(11, "shared", TIE, PROVIDER, 1).setReporter_caisi_role(reporterRole);
        shareIntoTheChart(11);
        readerRole.setRoleName("nurse");

        var page = select().getNotes();

        assertThat(page).extracting(NoteDisplay::getNoteId).containsExactly(5, 11);
        assertThat(page).extracting(NoteDisplay::isGroupNote).containsExactly(false, true);
        assertThat(page.get(1).isReadOnly()).isTrue();
        assertThat(page.get(1).getLocation()).isEqualTo("707");
    }

    @Test
    void shouldLeaveOutOnlyTheUnreadableGroupNotes_whenProgramsAreOn() {
        programs = true;
        addLocal(5, "own", new Date(TIE.getTime() - 1000), PROVIDER, 1);
        addLocal(11, "shared", TIE, PROVIDER, 1);
        addLocal(12, "no-role", TIE, PROVIDER, 1).setReporter_caisi_role("0");
        addLocal(13, "missing-role", TIE, PROVIDER, 1).setReporter_caisi_role(null);
        addLocal(14, "invalid-role", TIE, PROVIDER, 1).setReporter_caisi_role("-1");
        addLocal(15, "text-role", TIE, PROVIDER, 1).setReporter_caisi_role("doctor");
        addLocal(16, "oversized-role", TIE, PROVIDER, 1).setReporter_caisi_role("99999999999");
        addLocal(17, "deleted-role", TIE, PROVIDER, 1).setReporter_caisi_role("9");
        shareIntoTheChart(12, 13, 14, 15, 16, 17, 11);

        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(5, 11);
    }

    @Test
    void shouldApplyProviderRoleIssueAndOpenDateBounds_beforeSlicing() {
        programs = true;
        addLocal(1, "a", new Date(1000), PROVIDER, 1);
        addLocal(2, "b", new Date(2000), PROVIDER, 1);
        addLocal(3, "c", new Date(3000), PROVIDER, 1);
        addLocal(4, "d", new Date(2000), "other", 1);
        addLocal(5, "e", new Date(2000), PROVIDER, 1);
        metadata.get(4).put("reporter_caisi_role", "2");
        criteria.setProviders(new ArrayList<>(List.of(PROVIDER)));
        criteria.setRoles(new ArrayList<>(List.of("1")));
        criteria.setIssues(new ArrayList<>(List.of("7")));
        when(issues.getNoteIdsWhichHaveIssues(new String[]{"7"})).thenReturn(List.of(1, 2, 3, 4, 5));
        criteria.setStartDate(new Date(1000));
        criteria.setEndDate(new Date(3000));
        criteria.setMaxResults(1);
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(2);
        when(issues.getNoteIdsWhichHaveIssues(new String[]{"7"})).thenReturn(List.of(4));
        assertThat(select().getNotes()).isEmpty();
    }

    /**
     * While programs are off the note editor records no role (role 0), so choosing one would hide
     * every note typed since. With programs on the chosen role still selects the notes.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldFilterByRole_onlyWhileProgramsAreOn(boolean programsOn) {
        programs = programsOn;
        addLocal(1, "written-with-a-role", new Date(1000), PROVIDER, 1);
        addLocal(2, "written-while-programs-are-off", new Date(2000), PROVIDER, 1);
        metadata.get(1).put("reporter_caisi_role", "0");
        criteria.setRoles(new ArrayList<>(List.of("1")));

        for (boolean chart : List.of(true, false)) {
            criteria.setSliceFromEndOfList(chart);
            assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId)
                    .containsExactly(programsOn ? new Integer[]{1} : new Integer[]{1, 2});
        }
    }

    @Test
    void shouldApplyEitherDateBoundAndExcludeUndatedNotesWhenFiltering() {
        addLocal(1, "earlier", new Date(1000), PROVIDER, 1);
        addLocal(2, "later", new Date(3000), PROVIDER, 1);
        addLocal(3, "undated", null, PROVIDER, 1);

        criteria.setEndDate(new Date(2000));
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(1);
        criteria.setStartDate(new Date(2000));
        criteria.setEndDate(null);
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(2);
    }

    @Test
    void shouldPropagateHydrationFailureAndReloadTheEditedNote_onRetry() {
        var body = addLocal(7, "editable", TIE, PROVIDER, 1);
        when(notes.getNotes(List.of(7L))).thenThrow(new IllegalStateException("synthetic read failed"))
                .thenAnswer(call -> new ArrayList<>(List.of(body)));
        assertThatThrownBy(this::select).isInstanceOf(IllegalStateException.class);
        body.setNote("Synthetic edited note");
        assertThat(select().getNotes()).extracting(NoteDisplay::getNote).containsExactly("Synthetic edited note");
    }

    @Test
    void shouldKeepCollectionOrder_forNonDateSortsAndNullDatesLastForBothDateSorts() {
        addLocal(3, "later", new Date(3000), PROVIDER, 1);
        addLocal(2, "undated", null, PROVIDER, 1);
        addLocal(1, "earlier", new Date(1000), PROVIDER, 1);
        for (String sort : List.of("providerName", "programName", "roleName")) {
            criteria.setNoteSort(sort);
            assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(3, 2, 1);
        }
        criteria.setNoteSort("observation_date_desc");
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(3, 1, 2);
        criteria.setNoteSort("observation_date_asc");
        assertThat(select().getNotes()).extracting(NoteDisplay::getNoteId).containsExactly(1, 3, 2);
    }

    @Test
    void shouldSkipAMissingGroupBodyAndRetry_whenTheLinkChangesDuringLoading() {
        var sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        var link = new GroupNoteLink();
        link.setNoteId(11);
        link.setDemographicNo(PATIENT);
        link.setActive(true);
        link.setCreated(TIE);
        when(groups.findLinksByDemographic(PATIENT)).thenReturn(List.of(link));
        when(notes.getNotes(List.of(11L))).thenAnswer(call -> new ArrayList<>(bodies.values()));
        assertThat(select().getNotes()).isEmpty();
        var restored = addLocal(11, "restored-group", TIE, PROVIDER, 1);
        metadata.clear();
        restored.setDemographic_no("707");
        var result = select().getNotes();
        assertThat(result).extracting(NoteDisplay::getNote).containsExactly("Synthetic note 11");
        assertThat(result.get(0).isReadOnly()).isTrue();
    }

    @Test
    void shouldLoadIssueFlagsForAnExistingNote_whenTheCallerHasNoPreloadedAssociations() {
        var note = new CaseManagementNote();
        assertThat(new NoteDisplayLocal(null, note).isCpp()).isFalse();
        verify(issues, never()).getNoteIssues(org.mockito.ArgumentMatchers.anyInt());

        note.setId(8L);
        var definition = new Issue();
        definition.setCode("MedHistory");
        var issue = new CaseManagementIssue();
        issue.setIssue(definition);
        when(issues.getNoteIssues(8)).thenReturn(List.of(issue));

        var display = new NoteDisplayLocal(null, note);
        assertThat(display.containsIssue("MedHistory")).isTrue();
        assertThat(display.isCpp()).isTrue();
        verify(issues).getNoteIssues(8);
    }

    @Test
    void shouldRenderTheSelectedEditorsAndIssueFlags_withoutReadingAnInaccessibleProgramsNotes() {
        var selected = addLocal(8, "visible", TIE, PROVIDER, 1);
        addLocal(9, "hidden", TIE, PROVIDER, 99);
        var author = new Provider();
        author.setFirstName("Synthetic");
        author.setLastName("Editor");
        var definition = new Issue();
        definition.setCode("MedHistory");
        var link = new CaseManagementIssue();
        link.setIssue(definition);
        List<Long> editorNoteIds = new ArrayList<>();
        when(notes.getTimelineEditorNames(anyList())).thenAnswer(call -> {
            for (var note : call.<List<CaseManagementNote>>getArgument(0)) editorNoteIds.add(note.getId());
            return Map.of(selected.getId(), List.of(author.getFormattedName()));
        });
        when(notes.getTimelineIssues(List.of(8L))).thenReturn(Map.of(8L, List.of(link)));
        var page = select().getNotes();
        assertThat(page).hasSize(1);
        page.get(0).getEditorNames().clear();
        assertThat(page.get(0).getEditorNames()).containsExactly(author.getFormattedName());
        assertThat(selected.getEditors()).isEmpty();
        verify(notes, never()).getTimelineEditors(anyList());
        assertThat(page.get(0).containsIssue("MedHistory")).isTrue();
        assertThat(page.get(0).containsIssue("OMeds")).isFalse();
        assertThat(page.get(0).isCpp()).isTrue();
        assertThat(editorNoteIds).containsExactly(8L);
        verify(notes).getTimelineEditorNames(anyList());
        verify(notes).getTimelineIssues(List.of(8L));
        verify(issues, never()).getNoteIssues(org.mockito.ArgumentMatchers.anyInt());
    }


    @Test
    void shouldBoundGroupQueriesBeforePaginationWhenLinksSpanMultipleBatches() {
        var sysPrefs = createAndRegisterMock(SystemPreferencesDao.class);
        when(sysPrefs.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        var links = new ArrayList<GroupNoteLink>();
        for (int id = 1; id <= 501; id++) {
            var link = new GroupNoteLink();
            link.setNoteId(id);
            link.setDemographicNo(PATIENT);
            link.setActive(true);
            link.setCreated(TIE);
            links.add(link);
        }
        when(groups.findLinksByDemographic(PATIENT)).thenReturn(links);
        var sizes = new ArrayList<Integer>();
        when(notes.getNotes(anyList())).thenAnswer(call -> {
            List<Long> keys = call.getArgument(0);
            sizes.add(keys.size());
            return new ArrayList<CaseManagementNote>();
        });
        assertThat(select().getNotes()).isEmpty();
        assertThat(sizes).containsExactly(500, 1);
    }
}
