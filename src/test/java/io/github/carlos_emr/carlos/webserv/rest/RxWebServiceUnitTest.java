/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 RxWebServiceTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverterImpl;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;

import javax.naming.OperationNotSupportedException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.exception.AccessDeniedException;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConversionException;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PrescriptionConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.PrescriptionResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus;

/**
 * Unit tests for {@link RxWebService}.
 *
 * <p>Tests the REST prescription web service using mock implementations of
 * RxManager, DrugConverter, and SecurityInfoManager. Covers drug listing,
 * adding, updating, discontinuing, prescribing, and history operations.
 * Migrated from legacy JUnit 4 RxWebServiceTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RxWebService unit tests")
class RxWebServiceUnitTest {

    private RxWebService service;
    private LoggedInInfo clinician;

    // Public JSON properties of the release/2026.08 favourite. A strict reader rejects any unexpected member.
    private record ReleasedFavorite(Integer id, Integer favoriteId, String brandName, String genericName, String atc,
            String favoriteName, String regionalIdentifier, Integer providerNo, float takeMin, float takeMax,
            String frequency, Integer duration, String durationUnit, String route, String form, String method,
            Boolean prn, Integer repeats, Integer quantity, String instructions, Float strength, String strengthUnit,
            String externalProvider, Boolean longTerm, Boolean noSubstitutions) {}

    @BeforeEach
    void setUp() {
        clinician = org.mockito.Mockito.mock(LoggedInInfo.class);
        org.mockito.Mockito.when(clinician.getLoggedInProviderNo()).thenReturn("456");
        service = new TestableRxWebService();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "includeMedicationDetails=false", "includeMedicationDetails=true"})
    void shouldExposeTheExactFavouriteOwnerOnlyOnTheDetailedWire(String query) throws Exception {
        var original = new io.github.carlos_emr.carlos.commn.model.Favorite();
        original.setName("Test favourite");
        original.setProviderNo("000123");
        service.securityInfoManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        org.mockito.Mockito.when(service.securityInfoManager.hasPrivilege(clinician, "_rx", "r", null)).thenReturn(true);
        service.rxManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxManager.class);
        org.mockito.Mockito.when(service.rxManager.getFavorites("456")).thenReturn(java.util.List.of(original));
        service.favoriteConverter = new FavoriteConverterImpl(mock(FavoriteDao.class));
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, query);
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var favorite = service.favourites().getDrugs().getFirst();
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var json = mapper.readTree(mapper.writeValueAsBytes(favorite));
            var output = new java.io.StringWriter();
            jakarta.xml.bind.JAXBContext.newInstance(favorite.getClass()).createMarshaller().marshal(favorite, output);
            assertThat(json.path("providerNo").intValue()).isEqualTo(123);
            if (query.endsWith("true")) {
                assertThat(json.path("providerIdentifier").textValue()).isEqualTo("000123");
                assertThat(output.toString()).contains("<providerIdentifier>000123</providerIdentifier>");
            } else {
                assertThat(mapper.treeToValue(json, ReleasedFavorite.class).providerNo()).isEqualTo(123);
                assertThat(json.has("providerIdentifier")).isFalse();
                assertThat(output.toString()).doesNotContain("providerIdentifier");
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(CdsImportedDispenseUnitResolver.State.class)
    void shouldReadHistoricalDispenseEvidence_andRefuseUnconfirmedRenewals(CdsImportedDispenseUnitResolver.State state) throws Exception {
        Drug source=new Drug();
        source.setId(2); source.setDemographicId(1); source.setCdsCurrentness("CURRENT"); source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false); source.setNoSubs(false); source.setNonAuthoritative(false);
        source.setQuantity("1"); source.setUnit("puff"); source.setUnitName("puff"); source.setSpecial("Take as directed");
        source.setProviderNo("123"); source.setOutsideProviderName("Original clinician"); source.setDispenseInterval("7"); source.setRefillQuantity(7); source.setRefillDuration(7);
        service.rxManager=org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter=new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician,2)).thenReturn(source);
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician,1,RxManager.ALL)).thenReturn(java.util.List.of(source));
        org.mockito.Mockito.when(service.legacyProjection.hasMedicationSourceFields(1)).thenReturn(true);
        var resolution=org.mockito.Mockito.mock(CdsImportedDispenseUnitResolver.class);
        org.mockito.Mockito.when(resolution.state(source)).thenReturn(state);
        var message=new org.apache.cxf.message.MessageImpl();
        var exchange=new org.apache.cxf.message.ExchangeImpl(); exchange.setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING,"includeMedicationDetails=true");
        try(var resolver=org.mockito.Mockito.mockStatic(CdsImportedDispenseUnitResolver.class);
            var chain=org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            resolver.when(() -> CdsImportedDispenseUnitResolver.resolveWithHistory(
                    org.mockito.Mockito.eq(List.of(source)), org.mockito.Mockito.any())).thenReturn(resolution);
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var listing=service.drugs(1,null);
            assertThat(listing.getCdsSourceFields()).contains("demographicNo=1");
            var details=listing.getContent().get(0).getMedicationDetails();
            String expected=state==CdsImportedDispenseUnitResolver.State.CONFIRMED ? "puff" : null;
            assertThat(details.getDispenseUnit()).isEqualTo(expected);
            assertThat(details.getCdsDoseText()).isEqualTo("1");
            assertThat(details.getRequiresReconciliation()).isEqualTo(state==CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
            if (state==CdsImportedDispenseUnitResolver.State.UNCONFIRMED) {
                var failure=org.junit.jupiter.api.Assertions.assertThrows(
                        io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class,()->service.represcribe(2));
                var response=new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.IllegalArgumentExceptionMapper().toResponse(failure);
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(response.getHeaderString("X-Carlos-Rx-Review")).isEqualTo("dispensing");
            } else {
                // A renewal issued just before midnight has one start and written date.
                var midnight = java.time.LocalDate.of(2026, 12, 2).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant();
                Date issued = Date.from(midnight.minusMillis(1));
                DrugTo1 renewal;
                try (var clock = org.mockito.Mockito.mockStatic(RxUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                    clock.when(RxUtil::Today).thenReturn(issued, Date.from(midnight));
                    renewal = service.represcribe(2).getDrug();
                }
                assertThat(renewal.getRxDate()).isEqualTo(issued);
                assertThat(renewal.getMedicationDetails().getDispenseUnit()).isEqualTo(expected);
                assertThat(renewal.getInstructions()).isEqualTo("Take as directed");
                assertThat(renewal.getProviderNo()).isEqualTo("456");
                assertThat(renewal.getExternalProvider()).isNull();
                assertThat(renewal.getDrugId()).isEqualTo(2);
                assertThat(renewal.getRxDate()).isEqualTo(renewal.getWrittenDate()).isNotNull();
                assertThat(renewal.getEndDate()).isNull();
                var replacement = service.drugConverter.getAsDomainObject(clinician, renewal);
                replacement.prepareForReplacement(source);
                assertThat(replacement.getProviderNo()).isEqualTo("456");
                assertThat(source.getProviderNo()).isEqualTo("123");
                assertThat(source.getOutsideProviderName()).isEqualTo("Original clinician");
                assertThat(replacement.getDispenseInterval()).isEqualTo("7");
                assertThat(replacement.getRefillQuantity()).isEqualTo(7);
                assertThat(replacement.getRefillDuration()).isEqualTo(7);
                renewal.setDispenseIntervalNumber(null);
                renewal.setRefillQuantity(null);
                renewal.setRefillDuration(0);
                var partial = service.drugConverter.getAsDomainObject(clinician, renewal);
                partial.prepareForReplacement(source);
                assertThat(partial.getDispenseInterval()).isEqualTo("7");
                assertThat(partial.getRefillQuantity()).isEqualTo(7);
                assertThat(partial.getRefillDuration()).isZero();
                renewal.setDispenseIntervalNumber("14");
                renewal.setRefillQuantity(14);
                renewal.setRefillDuration(null);
                var changed = service.drugConverter.getAsDomainObject(clinician, renewal);
                changed.prepareForReplacement(source);
                assertThat(changed.getDispenseInterval()).isEqualTo("14");
                assertThat(changed.getRefillQuantity()).isEqualTo(14);
                assertThat(changed.getRefillDuration()).isEqualTo(7);
            }
            assertThat(source.getUnitName()).isEqualTo("puff");
            for (String preference : java.util.List.of("", "includeMedicationDetails=false")) {
                message.put(org.apache.cxf.message.Message.QUERY_STRING, preference);
                assertThatThrownBy(() -> service.represcribe(2)).isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.class);
            }
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"REST list", "REST full chart", "REST renewal", "REST embedded quantity", "legacy renewal", "editor selection", "editor single", "chart annotation"})
    void shouldOmitAnInheritedDoseUnit_whenReadingOrRenewingANativeOrder(String path) throws Exception {
        var imported = new Drug();
        imported.setId(1);
        imported.setDemographicId(1);
        imported.setCustomName("Synthetic medication");
        imported.setCdsCurrentness("CURRENT");
        imported.setUnit("mg");
        imported.setUnitName("mg");
        imported.archive(Drug.REPRESCRIBED, new Date());

        var nativeOrder = new Drug();
        nativeOrder.setCreateDate(imported.getArchivedDate());
        nativeOrder.setId(2);
        nativeOrder.setDemographicId(1);
        nativeOrder.setProviderNo("123");
        nativeOrder.setCustomName(imported.getCustomName());
        nativeOrder.setUnit("mg");
        nativeOrder.setUnitName("mg");
        nativeOrder.setQuantity("30");
        nativeOrder.setTakeMin(5f);
        nativeOrder.setTakeMax(5f);
        nativeOrder.setSpecial("Take as directed");
        boolean embedded = path.equals("REST embedded quantity");
        if (embedded) {
            nativeOrder.setQuantity("100 mL");
            nativeOrder.setRepeat(0);
            nativeOrder.setSpecial("Take as directed\nQty:100 mL Repeats:0");
        }
        var chart = List.of(nativeOrder, imported);
        var dao = mock(DrugDao.class);
        org.mockito.Mockito.when(dao.findByDemographicId(1)).thenReturn(chart);
        org.mockito.Mockito.when(dao.find(2)).thenReturn(nativeOrder);
        org.mockito.Mockito.when(dao.findSelectedForPatient(1, List.of(2))).thenReturn(List.of(nativeOrder));
        var receipt = CdsMedicationReceiptFixture.receipt(imported, "mg", null, true, "mg");
        var receipts = mock(CdsImportPreparationDao.class);
        org.mockito.Mockito.doAnswer(call -> {
            call.<java.util.function.Consumer<CdsImportPreparationDao.MedicationReceipt>>getArgument(2).accept(receipt);
            return null;
        }).when(receipts).forEachMedicationReceipt(org.mockito.Mockito.eq(1),
                org.mockito.Mockito.eq(java.util.Set.of("drugs/1")), org.mockito.Mockito.any());
        var configuration = mock(CdsImportConfigurationService.class);
        org.mockito.Mockito.when(configuration.nativeBaselineKeys()).thenReturn(CdsMedicationReceiptFixture.KEYS);
        service.rxManager = mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician, 2)).thenReturn(nativeOrder);
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxStatus.ALL)).thenReturn(chart);
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxManager.CURRENT)).thenReturn(List.of(nativeOrder));
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var beans = org.mockito.Mockito.mockStatic(SpringUtils.class);
             var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            beans.when(() -> SpringUtils.getBean(DrugDao.class)).thenReturn(dao);
            beans.when(() -> SpringUtils.getBean(CdsImportPreparationDao.class)).thenReturn(receipts);
            beans.when(() -> SpringUtils.getBean(CdsImportConfigurationService.class)).thenReturn(configuration);
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            if (path.equals("chart annotation")) {
                var note = new CaseManagementNote();
                note.setId(101L);
                note.setDemographic_no("1");
                var link = new CaseManagementNoteLink(CaseManagementNoteLink.DRUGS, 2L, note.getId());
                var links = mock(CaseManagementNoteLinkDAO.class);
                beans.when(() -> SpringUtils.getBean(CaseManagementNoteLinkDAO.class)).thenReturn(links);
                org.mockito.Mockito.when(links.getLastLinkByNote(note.getId())).thenReturn(link);
                org.mockito.Mockito.when(dao.findByDemographicIdAndDrugId(1, 2)).thenReturn(List.of(nativeOrder));

                var prescription = note.getRxFromAnnotation(link);
                assertThat(prescription.getRecordedQuantity()).isEqualTo("30");
                assertThat(prescription.getRecordedUnitName()).isNull();
                assertThat(prescription.getUnit()).isEqualTo("mg");
            } else if (path.startsWith("editor")) {
                var editor = new RxPrescriptionData();
                var card = path.equals("editor selection") ? editor.getRenewalSelection(1, List.of(2)).get(2)
                        : editor.getPrescriptionIfPresent(2);
                var renewal = editor.newPrescription("456", 1, card);
                assertThat(renewal.getRecordedQuantity()).isEqualTo("30");
                assertThat(renewal.getRecordedUnitName()).isNull();
            } else if (path.equals("legacy renewal")) {
                message.put(org.apache.cxf.message.Message.QUERY_STRING, "");
                assertThatThrownBy(() -> service.represcribe(2)).isInstanceOf(
                        io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException.class);
            } else {
                var result = switch (path) {
                    case "REST list" -> service.drugs(1, RxManager.CURRENT).getContent().getFirst();
                    case "REST full chart" -> service.getAllDrugs(1).getContent().getFirst();
                    default -> service.represcribe(2).getDrug();
                };
                var details = result.getMedicationDetails();
                assertThat(details.getQuantityText()).isEqualTo(embedded ? "100 mL" : "30");
                if (embedded) assertThat(result.getInstructions()).isEqualTo("Take as directed");
                assertThat(details.getDispenseUnit()).isNull();
                assertThat(details.getRequiresReconciliation()).isTrue();
            }
            assertThat(nativeOrder.getUnitName()).isEqualTo("mg");
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "missing", value = {
            "CURRENT,false,false,false,false", "HISTORICAL,false,false,false,true",
            "CURRENT,true,false,false,true", "CURRENT,missing,false,false,true",
            "CURRENT,false,missing,false,true", "CURRENT,false,true,false,false",
            "CURRENT,false,false,true,true", "CURRENT,false,false,missing,true"
    })
    void shouldShowEveryReasonForReview_whenReadingAnImportedMedicationList(String currentness,
            Boolean incomplete, Boolean noSubstitutions, Boolean nonAuthoritative, boolean review) throws Exception {
        var drug = new Drug();
        drug.setId(2);
        drug.setDemographicId(1);
        drug.setCdsCurrentness(currentness);
        drug.setCdsDoseText("1");
        drug.setCdsProjectionIncomplete(incomplete);
        drug.setNoSubs(noSubstitutions);
        drug.setNonAuthoritative(nonAuthoritative);
        drug.setUnit("tablet");
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxManager.ALL)).thenReturn(java.util.List.of(drug));
        org.mockito.Mockito.when(service.legacyProjection.hasMedicationSourceFields(1)).thenReturn(true);
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var listing = service.drugs(1);
            assertThat(listing.getCdsSourceFields()).contains("demographicNo=1");
            var details = listing.getContent().getFirst().getMedicationDetails();
            assertThat(details.getCdsCurrentness()).isEqualTo(currentness);
            assertThat(details.getDispenseUnit()).isNull();
            assertThat(details.getRequiresReconciliation()).isEqualTo(review);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"as directed", "1.00000001"})
    void shouldReturnTheLiteralImportedDoseForReview_whenItCannotBeRepresentedAsLegacyBounds(String recorded) throws Exception {
        var dose = new Drug();
        dose.setId(2);
        dose.setDemographicId(1);
        dose.setCdsCurrentness("CURRENT");
        dose.setCdsProjectionIncomplete(false);
        dose.setNonAuthoritative(false);
        dose.setNoSubs(false);
        dose.setCdsDoseText(recorded);
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxManager.ALL)).thenReturn(java.util.List.of(dose));
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var row = service.drugs(1).getContent().getFirst();
            assertThat(row.getTakeMin()).isZero();
            assertThat(row.getTakeMax()).isZero();
            assertThat(row.getMedicationDetails().getCdsDoseText()).isEqualTo(recorded);
            assertThat(row.getMedicationDetails().getRequiresReconciliation()).isTrue();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRetainAnUnknownNativeDoseBoundOnADetailedJsonOrXmlRoundTrip(boolean minimumMissing) throws Exception {
        var drug = new Drug();
        drug.setId(2);
        drug.setDemographicId(1);
        drug.setProviderNo("456");
        drug.setCustomName("Synthetic medication");
        if (minimumMissing) drug.setTakeMax(2f);
        else drug.setTakeMin(2f);
        int missingFlag = minimumMissing ? 1 : 2;
        drug.restoreNullDefaultColumns(missingFlag);
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxManager.ALL)).thenReturn(List.of(drug));
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        org.mockito.Mockito.when(dao.find((Object) 2)).thenReturn(drug);
        var stored = new java.util.concurrent.atomic.AtomicReference<Drug>();
        org.mockito.Mockito.when(dao.addNewDrug(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            Drug replacement = call.getArgument(0);
            replacement.setId(3);
            stored.set(replacement);
            return true;
        });
        var writer = new RxManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "drugDao", dao);
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "securityInfoManager", service.securityInfoManager);
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class);
             var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var detailed = service.drugs(1).getContent().getFirst();
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            mapper.setAnnotationIntrospector(new com.fasterxml.jackson.databind.introspect.AnnotationIntrospectorPair(
                    new com.fasterxml.jackson.databind.introspect.JacksonAnnotationIntrospector(),
                    new io.github.carlos_emr.carlos.webserv.rest.util.RestXmlAnnotationIntrospector(mapper.getTypeFactory())));
            var json = mapper.writeValueAsString(detailed);
            String missingField = minimumMissing ? "takeMin" : "takeMax";
            assertThat(mapper.readTree(json).get(missingField).isNull()).isTrue();
            var xml = jakarta.xml.bind.JAXBContext.newInstance(DrugTo1.class);
            var xmlText = new java.io.StringWriter();
            xml.createMarshaller().marshal(detailed, xmlText);
            assertThat(xmlText.toString()).doesNotContain("<" + missingField + ">");
            service.rxManager = writer;
            for (DrugTo1 response : List.of(mapper.readValue(json, DrugTo1.class), (DrugTo1) xml.createUnmarshaller()
                    .unmarshal(new java.io.StringReader(xmlText.toString())))) {
                response.setFrequency("BID");
                drug.setArchived(false);
                var edited = service.updateDrug(response, 1);
                assertThat(edited.getDrug()).as(edited.getMessage()).isNotNull();
                assertThat(stored.get().nullDefaultColumnsMask() & 3).isEqualTo(missingFlag);
                assertThat(stored.get().getFreqCode()).isEqualTo("BID");

                if (minimumMissing) response.setTakeMin(0f);
                else response.setTakeMax(0f);
                drug.setArchived(false);
                var zero = service.updateDrug(response, 1);
                assertThat(zero.getDrug()).as(zero.getMessage()).isNotNull();
                assertThat(stored.get().nullDefaultColumnsMask() & 3).isZero();
            }
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"none,false,false", "written,true,false", "start,true,false", "end,false,false",
            "none,false,true", "written,true,true", "start,true,true", "end,false,true",
            "written+start,true,true", "written+end,false,true", "start+end,true,true", "written+start,true,false"})
    void shouldPreserveOmittedImportedDatesAndPrecision_whenEditingDetailedHistory(
            String editedAnchor, boolean unknownStart, boolean batch) throws Exception {
        var source = new Drug();
        source.setId(2);
        source.setDemographicId(1);
        source.setProviderNo("456");
        source.setGenericName("Synthetic imported medication");
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false);
        source.setNoSubs(false);
        source.setNonAuthoritative(false);
        source.setTakeMin(1f);
        source.setTakeMax(1f);
        source.setSpecial("Take as directed");
        var written = java.sql.Date.valueOf("2024-01-01");
        var start = unknownStart ? null : java.sql.Date.valueOf("2024-02-01");
        var end = java.sql.Date.valueOf("2024-02-28");
        Date edited = "written+start".equals(editedAnchor)
                ? org.apache.commons.lang3.time.DateUtils.addHours(end, 12) : java.sql.Date.valueOf("2024-02-15");
        source.setWrittenDate(written);
        source.setRxDate(start);
        source.setStartDateUnknown(unknownStart);
        source.setEndDate(end);
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrugs(clinician, 1, RxManager.ALL)).thenReturn(List.of(source));
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        org.mockito.Mockito.when(dao.find((Object) 2)).thenReturn(source);
        var stored = new java.util.concurrent.atomic.AtomicReference<Drug>();
        org.mockito.Mockito.when(dao.addNewDrug(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            Drug replacement = call.getArgument(0);
            replacement.setId(3);
            stored.set(replacement);
            return true;
        });
        var writer = new RxManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "drugDao", dao);
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "securityInfoManager", service.securityInfoManager);
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class);
             var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var detailed = service.drugs(1).getContent().getFirst();
            assertThat(detailed.getWrittenDate()).isNull();
            assertThat(detailed.getRxDate()).isNull();
            assertThat(detailed.getEndDate()).isNull();
            detailed.setFrequency("BID");
            if (editedAnchor.contains("written")) detailed.setWrittenDate(edited);
            if (editedAnchor.contains("start")) detailed.setRxDate(edited);
            if (editedAnchor.contains("end")) detailed.setEndDate(edited);
            service.rxManager = writer;
            if (batch) {
                configureBatchHeader(writer);
                var prescribed = service.prescribe(List.of(detailed), 1);
                assertThat(prescribed.isSuccess()).as(prescribed.getMessage()).isTrue();
            } else {
                var updated = service.updateDrug(detailed, 1);
                assertThat(updated.getDrug()).as(updated.getMessage()).isNotNull();
            }
            assertThat(stored.get().getFreqCode()).isEqualTo("BID");
            assertThat(stored.get().getWrittenDate()).isEqualTo(editedAnchor.contains("written") ? edited : written);
            assertThat(stored.get().getRxDate()).isEqualTo(editedAnchor.contains("start") ? edited : start);
            assertThat(stored.get().getEndDate()).isEqualTo(editedAnchor.contains("end") ? edited : end);
            assertThat(stored.get().getStartDateUnknown()).isEqualTo(unknownStart && !editedAnchor.contains("start"));
            org.mockito.Mockito.verify(dao).copyVersionDetails(2, 3, !editedAnchor.contains("written"), !editedAnchor.contains("start"));
        }
    }

    private void configureBatchHeader(RxManagerImpl writer) {
        var header = new Prescription() {
            @Override public Integer getId() { return 7; }
        };
        header.setDemographicId(1);
        header.setProviderNo("456");
        var headers = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.PrescriptionManager.class);
        org.mockito.Mockito.when(headers.createNewPrescription(
                org.mockito.ArgumentMatchers.eq(clinician), org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.eq(1))).thenReturn(header);
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "prescriptionManager", headers);
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,true"})
    void shouldCalculateTheCourseDatesForDetailedRenewals(boolean imported, boolean detailed) {
        var source = new Drug();
        source.setId(2);
        source.setDemographicId(1);
        source.setProviderNo("123");
        source.setGenericName("Synthetic medication");
        source.setTakeMin(1f);
        source.setTakeMax(1f);
        source.setDuration("1");
        source.setDurUnit("W");
        source.setRepeat(1);
        source.setSpecial("Take as directed");
        var oldStart = java.sql.Date.valueOf("2024-01-01");
        var oldEnd = java.sql.Date.valueOf("2024-01-15");
        source.setRxDate(oldStart);
        source.setWrittenDate(oldStart);
        source.setEndDate(oldEnd);
        if (imported) {
            source.setCdsCurrentness("CURRENT");
            source.setCdsDoseText("1");
            source.setCdsProjectionIncomplete(false);
            source.setNoSubs(false);
            source.setNonAuthoritative(false);
        }
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician, 2)).thenReturn(source);
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=" + detailed);
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var renewal = service.represcribe(2).getDrug();
            if (detailed) {
                assertThat(renewal.getRxDate()).isAfter(oldStart);
                assertThat(renewal.getWrittenDate()).isEqualTo(renewal.getRxDate());
                assertThat(renewal.getEndDate()).isEqualTo(org.apache.commons.lang3.time.DateUtils.addDays(renewal.getRxDate(), 14));
                assertThat(service.drugConverter.getAsDomainObject(clinician, renewal).isCurrent()).isTrue();
            } else {
                assertThat(renewal.getRxDate()).isEqualTo(oldStart);
                assertThat(renewal.getEndDate()).isEqualTo(oldEnd);
            }
        }
        assertThat(source.getEndDate()).isEqualTo(oldEnd);
    }

    @Test
    void shouldPrescribeADetailedRenewalWithAWholeDecimalCourse() throws Exception {
        assertRenewalCourse(false, "7.0", "D", "json", 0, null, "P7D", false);
    }

    @ParameterizedTest
    @CsvSource({",D,json,2,30,", ",D,xml,0,,", "7,,json,0,,", "7.0,D,xml,2,30,P67D", "1,W,json,1,,P14D",
            "1,M,json,0,,P1M", "1,Y,xml,0,,P1Y", "7,X,json,0,,", "as directed,D,xml,0,,",
            "0,D,json,0,,", "1.5,D,json,0,,", "2147483647,D,json,0,,"})
    void shouldRequireAnEndDate_whenTheImportedRenewalHasNoRepresentableTreatmentCourse(
            String duration, String unit, String format, int repeats, Integer refillDays, String expectedPeriod) throws Exception {
        assertRenewalCourse(true, duration, unit, format, repeats, refillDays, expectedPeriod, false);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"json", "xml"})
    void shouldRequireAnEndDate_whenUpdatingAnIncompleteImportedRenewal(String format) throws Exception {
        assertRenewalCourse(true, null, "D", format, 0, null, null, true);
    }

    private void assertRenewalCourse(boolean imported, String duration, String unit, String format,
            int repeats, Integer refillDays, String expectedPeriod, boolean singleUpdate) throws Exception {
        var source = new Drug();
        source.setId(2);
        source.setDemographicId(1);
        source.setProviderNo("123");
        source.setGenericName("Synthetic medication");
        source.setTakeMin(1f);
        source.setTakeMax(1f);
        source.setDuration(duration);
        source.setDurUnit(unit);
        if (imported) {
            source.setCdsCurrentness("CURRENT");
            source.setCdsDoseText("1");
            source.setCdsProjectionIncomplete(false);
            source.setNoSubs(false);
            source.setNonAuthoritative(false);
            if ("xml".equals(format)) source.setEndDate(java.sql.Date.valueOf("2024-01-15"));
            source.setQuantity("4");
            source.setRepeat(repeats);
            source.setImportedRefillDuration(refillDays);
        }
        source.setSpecial("Take as directed");
        service.rxManager = mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician, 2)).thenReturn(source);
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        org.mockito.Mockito.when(dao.find((Object) 2)).thenReturn(source);
        var stored = new java.util.concurrent.atomic.AtomicReference<Drug>();
        org.mockito.Mockito.when(dao.addNewDrug(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            Drug replacement = call.getArgument(0);
            replacement.setId(3);
            stored.set(replacement);
            return true;
        });
        var writer = new RxManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "drugDao", dao);
        org.springframework.test.util.ReflectionTestUtils.setField(writer, "securityInfoManager", service.securityInfoManager);
        configureBatchHeader(writer);
        var message = new org.apache.cxf.message.MessageImpl();
        new org.apache.cxf.message.ExchangeImpl().setInMessage(message);
        message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class);
             var audit = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var response = service.represcribe(2);
            var renewal = roundTripRenewal(response.getDrug(), format);
            service.rxManager = writer;
            if (expectedPeriod == null) {
                assertThat(renewal.getEndDate()).isNull();
                assertThat(response.getMessage()).contains("Select an end date");
                assertRenewalRefused(renewal, singleUpdate, response.getMessage());
                assertThat(stored.get()).isNull();
                org.mockito.Mockito.verifyNoInteractions(dao);

                // A detailed client compiled before the prompt field can omit it. The stored
                // source still has no end date usable for the submitted issue date.
                var mapper = io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers.oauthSurface();
                com.fasterxml.jackson.databind.node.ObjectNode oldClient = mapper.valueToTree(renewal);
                var detailFields = (com.fasterxml.jackson.databind.node.ObjectNode) oldClient.get("medicationDetails");
                assertThat(detailFields.remove("endDateRequired").asBoolean()).isTrue();
                var withoutPrompt = mapper.treeToValue(oldClient, DrugTo1.class);
                assertRenewalRefused(withoutPrompt, singleUpdate, response.getMessage());
                assertThat(source.isArchived()).isFalse();
                org.mockito.Mockito.verify(dao, org.mockito.Mockito.never()).addNewDrug(org.mockito.ArgumentMatchers.any());
                org.mockito.Mockito.verify(dao, org.mockito.Mockito.never()).merge(org.mockito.ArgumentMatchers.any());
                org.mockito.Mockito.verifyNoInteractions(
                        org.springframework.test.util.ReflectionTestUtils.getField(writer, "prescriptionManager"));
                renewal.setEndDate("xml".equals(format)
                        ? org.apache.commons.lang3.time.DateUtils.truncate(renewal.getRxDate(), java.util.Calendar.DATE)
                        : org.apache.commons.lang3.time.DateUtils.addDays(renewal.getRxDate(), 9));
            } else {
                var start = renewal.getRxDate().toInstant().atZone(java.time.ZoneId.systemDefault());
                assertThat(renewal.getEndDate()).isEqualTo(Date.from(start.plus(java.time.Period.parse(expectedPeriod)).toInstant()));
            }
            if (singleUpdate) {
                var updated = service.routeUpdateDrug(renewal, 1, null);
                assertThat(updated.isSuccess()).as(updated.getMessage()).isTrue();
            } else {
                var prescribed = service.prescribe(List.of(renewal), 1);
                assertThat(prescribed.isSuccess()).as(prescribed.getMessage()).isTrue();
            }
            assertThat(stored.get().getEndDate()).isEqualTo(renewal.getEndDate());
            assertThat(stored.get().getDuration()).isEqualTo(duration);
            assertThat(stored.get().isCurrent()).isTrue();
        }
    }

    private void assertRenewalRefused(DrugTo1 draft, boolean singleUpdate, String prompt) {
        if (singleUpdate) {
            var refused = service.routeUpdateDrug(draft, 1, null);
            assertThat(refused.isSuccess()).isFalse();
            assertThat(refused.getMessage()).isEqualTo(prompt);
        } else {
            var refused = service.prescribe(List.of(draft), 1);
            assertThat(refused.isSuccess()).isFalse();
            assertThat(refused.getMessage()).isEqualTo(prompt);
        }
    }

    private static DrugTo1 roundTripRenewal(DrugTo1 draft, String format) throws Exception {
        if ("xml".equals(format)) {
            var jaxb = jakarta.xml.bind.JAXBContext.newInstance(DrugTo1.class);
            var buffer = new java.io.StringWriter();
            jaxb.createMarshaller().marshal(draft, buffer);
            return (DrugTo1) jaxb.createUnmarshaller().unmarshal(new java.io.StringReader(buffer.toString()));
        }
        var mapper = io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers.oauthSurface();
        return mapper.readValue(mapper.writeValueAsBytes(draft), DrugTo1.class);
    }

    @Test
    void shouldKeepTheWrittenPackageSize_whenTheRestRenewalReturnsNoPatientDirections() {
        Drug source = new Drug();
        source.setId(2);
        source.setDemographicId(1);
        source.setProviderNo("123");
        source.setGenericName("Synthetic product");
        source.setQuantity("1");
        source.setUnitName("box");
        source.setRepeat(0);
        source.setSpecial("Mitte:1 box (30 tablets) Repeats:0");
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        service.drugConverter = new DrugConverterImpl();
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician, 2)).thenReturn(source);

        var read = service.represcribe(2).getDrug();
        assertThat(read.getInstructions()).isEmpty();
        var replacement = service.drugConverter.getAsDomainObject(clinician, read);
        assertThat(replacement.getSpecial()).isNull();
        replacement.prepareForReplacement(source);
        assertThat(replacement.getSpecial()).isEqualTo("Mitte:1 box (30 tablets) Repeats:0");
        assertThat(replacement.getQuantity()).isEqualTo("1");
        assertThat(replacement.getUnitName()).isEqualTo("box");
        assertThat(source.isArchived()).isFalse();
    }

    @Test
    void shouldDropGeneratedDispenseFooter_whenPreparingRestRenewal() {
        Drug source = new Drug();
        source.setId(2);
        source.setDemographicId(1);
        source.setQuantity("1/2");
        source.setUnitName("bottle");
        source.setRepeat(2);
        String directions = "Take as directed. Qty:1/2 tablet with food";
        source.setSpecial(directions + "\nQty/Mitte:1/2 bottle\nRepeats:2");
        service.rxManager = org.mockito.Mockito.mock(RxManager.class);
        org.mockito.Mockito.when(service.rxManager.getDrug(clinician, 2)).thenReturn(source);

        source.setArchived(true);
        assertThatThrownBy(() -> service.represcribe(2)).isInstanceOf(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict.class);
        assertThat(source.isArchived()).isTrue();
        source.setArchived(false);
        DrugResponse response = service.represcribe(2);

        assertThat(response.getDrug().getInstructions()).isEqualTo(directions);
        assertThat(source.getSpecial()).endsWith("Qty/Mitte:1/2 bottle\nRepeats:2");

        source.setQuantity("3");
        assertThatThrownBy(() -> service.represcribe(2))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(source.getQuantity()).isEqualTo("3");
        source.setQuantity("1/2");
        source.setSpecial(directions + "\nQty/Mitte:1/2 bottle\nRepeats:2");
        source.setRepeat(null);
        assertThatThrownBy(() -> service.represcribe(2))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(source.getSpecial()).endsWith("Qty/Mitte:1/2 bottle\nRepeats:2");
    }

    @Test
    void shouldPreserveUnicodeText_whenPrintingPrescriptionPdf() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        prescriptionPdf("Nguyễn Łukasz İstanbul ≥ 5 ≤ 9").write(bytes);
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(bytes.toByteArray())) {
            org.assertj.core.api.Assertions.assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("Nguyễn Łukasz İstanbul ≥ 5 ≤ 9");
            for (var name : pdf.getPage(0).getResources().getFontNames()) {
                org.assertj.core.api.Assertions.assertThat(pdf.getPage(0).getResources().getFont(name).isEmbedded()).isTrue();
            }
        }
    }

    @Test
    void shouldPropagateWriteFailure_whenPrescriptionOutputFails() throws Exception {
        var stream = prescriptionPdf("Synthetic prescription");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> stream.write(new java.io.OutputStream() {
            @Override public void write(int value) throws java.io.IOException { throw new java.io.IOException("write failed"); }
        })).isInstanceOf(java.io.IOException.class).hasMessage("Prescription PDF could not be generated");
    }

    private jakarta.ws.rs.core.StreamingOutput prescriptionPdf(String text) {
        service.prescriptionManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.PrescriptionManager.class);
        var script = new Prescription();
        script.setDemographicId(1);
        org.mockito.Mockito.when(service.prescriptionManager.getPrescription(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(1))).thenReturn(script);
        org.mockito.Mockito.when(service.prescriptionManager.getDrugsByScriptNo(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(1), org.mockito.ArgumentMatchers.isNull())).thenReturn(java.util.List.of());
        service.demographicManager = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.PrintRxTo1();
        request.setWidth(612f);
        request.setHeight(792f);
        var point = new io.github.carlos_emr.carlos.webserv.rest.to.model.PrintPointTo1();
        point.setText(text);
        point.setX(36);
        point.setY(720);
        point.setFontSize(10);
        request.setPrintPoints(java.util.List.of(point));
        try (var log = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            return service.print(1, 1, new org.springframework.mock.web.MockHttpServletRequest(), request);
        }
    }

    @Test
    void shouldPreserveLegacyVersionOmission_whenNoCxfOptInIsPresent() throws Exception {
        var drugs = service.rxManager.getDrugs(clinician, 1, RxStatus.ALL);
        drugs.get(0).setRowVersion(31L);
        drugs.get(1).setRowVersion(32L);
        var legacy = service.getAllDrugs(1).getContent();
        assertThat(legacy).allSatisfy(drug -> assertThat(drug.getRowVersion()).isNull());
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(legacy)).doesNotContain("rowVersion");
        var context = jakarta.xml.bind.JAXBContext.newInstance(DrugTo1.class);
        var xml = new java.io.StringWriter();
        context.createMarshaller().marshal(legacy.get(0), xml);
        assertThat(xml.toString()).doesNotContain("rowVersion");
    }

    private DrugTo1 createTestTransferObject() {
        DrugTo1 t = new DrugTo1();
        Date startDate = new Date();
        Date endDate = new Date();
        Date archivedDate = new Date();

        t.setDrugId(1);
        t.setDemographicNo(1);
        t.setProviderNo("1");
        t.setGenericName("bangbar");
        t.setBrandName("foobar");
        t.setRegionalIdentifier("12345");
        t.setAtc("abcde");
        t.setTakeMax((float) 2.0);
        t.setTakeMin((float) 1.0);
        t.setRxDate((Date) startDate.clone());
        t.setEndDate((Date) endDate.clone());
        t.setFrequency("BID");
        t.setDuration(28);
        t.setDurationUnit("D");
        t.setRoute("PO");
        t.setForm("TAB");
        t.setPrn(false);
        t.setMethod("take");
        t.setRepeats(5);
        t.setInstructions("some string");
        t.setArchived(false);
        t.setArchivedReason("reason");
        t.setArchivedDate((Date) archivedDate.clone());
        t.setNoSubstitutions(false);
        t.setLongTerm(false);
        t.setExternalProvider(null);
        return t;
    }

    private Drug createTestDrug() {
        Date startDate = new Date();
        Date endDate = new Date();
        Date archivedDate = new Date();

        Drug d = new Drug();
        d.setId(1);
        d.setDemographicId(1);
        d.setProviderNo("1");
        d.setBrandName("Foobar");
        d.setGenericName("Barbang");
        d.setRegionalIdentifier("12345");
        d.setAtc("abcde");
        d.setTakeMax(2);
        d.setTakeMin(1);
        d.setRxDate((Date) startDate.clone());
        d.setEndDate((Date) endDate.clone());
        d.setFreqCode("BID");
        d.setDuration("28");
        d.setDurUnit("D");
        d.setRoute("PO");
        d.setDrugForm("TAB");
        d.setPrn(true);
        d.setMethod("Take");
        d.setRepeat(5);
        d.setSpecial("some string");
        d.setArchived(false);
        d.setArchivedDate((Date) archivedDate.clone());
        d.setArchivedReason("reason");
        return d;
    }

    /** Tests for drug listing operations. */
    @Nested
    @DisplayName("Drug listing")
    class DrugListing {

        @Test
        @DisplayName("should return all drugs when no status filter specified")
        void shouldReturnAllDrugs_whenNoStatusFilter() throws OperationNotSupportedException {
            DrugSearchResponse resp = service.drugs(1, null);
            assertThat(resp.getContent()).hasSize(2);
            assertThat(resp.getContent().get(0).getBrandName()).isEqualTo("Aspirin");
            assertThat(resp.getContent().get(0).getGenericName()).isEqualTo("ASA");
            assertThat(resp.getContent().get(0).getDrugId()).isEqualTo(1);
            assertThat(resp.getContent().get(1).getBrandName()).isEqualTo("Tylenol");
            assertThat(resp.getContent().get(1).getGenericName()).isEqualTo("Acetaminophen");
            assertThat(resp.getContent().get(1).getDrugId()).isEqualTo(2);
        }

        @Test
        @DisplayName("should return only current drugs when status is CURRENT")
        void shouldReturnCurrentDrugs_whenStatusIsCurrent() throws OperationNotSupportedException {
            DrugSearchResponse resp = service.drugs(1, RxManager.CURRENT);
            assertThat(resp.getContent()).hasSize(1);
            assertThat(resp.getContent().get(0).getBrandName()).isEqualTo("Tylenol");
            assertThat(resp.getContent().get(0).getGenericName()).isEqualTo("Acetaminophen");
            assertThat(resp.getContent().get(0).getDrugId()).isEqualTo(2);
        }

        @Test
        @DisplayName("should return only archived drugs when status is ARCHIVED")
        void shouldReturnArchivedDrugs_whenStatusIsArchived() throws OperationNotSupportedException {
            DrugSearchResponse resp = service.drugs(1, RxManager.ARCHIVED);
            assertThat(resp.getContent()).hasSize(1);
            assertThat(resp.getContent().get(0).getBrandName()).isEqualTo("Aspirin");
            assertThat(resp.getContent().get(0).getGenericName()).isEqualTo("ASA");
            assertThat(resp.getContent().get(0).getDrugId()).isEqualTo(1);
        }

        @Test
        @DisplayName("should throw OperationNotSupportedException for invalid status")
        void shouldThrowException_whenInvalidStatus() {
            assertThatThrownBy(() -> service.drugs(1, "foobar"))
                    .isInstanceOf(OperationNotSupportedException.class);
        }

        @Test
        @DisplayName("should throw RuntimeException when privilege check fails")
        void shouldThrowRuntimeException_whenPrivilegeCheckFails() {
            assertThatThrownBy(() -> service.drugs(6, null))
                    .isInstanceOf(RuntimeException.class);
        }

        @Test
        @DisplayName("should map all status path to all drugs")
        void shouldMapAllStatusPath_toAllDrugs() {
            DrugSearchResponse resp = service.drugs("all", 1);
            assertThat(resp.getContent()).hasSize(2);
            assertThat(resp.getContent().get(0).getBrandName()).isEqualTo("Aspirin");
            assertThat(resp.getContent().get(1).getBrandName()).isEqualTo("Tylenol");
        }

        @ParameterizedTest(name = "should map {0} status path to {1}")
        @CsvSource({
                "current,Tylenol",
                "archived,Aspirin",
                "longterm,Metformin XR"
        })
        void shouldMapSingleDrugStatusPaths_toExpectedBrand(String status, String expectedBrandName) {
            DrugSearchResponse resp = service.drugs(status, 1);
            assertThat(resp.getContent()).hasSize(1);
            assertThat(resp.getContent().get(0).getBrandName()).isEqualTo(expectedBrandName);
        }

        @Test
        @DisplayName("should deny access for unauthorized demographic across status paths")
        void shouldDenyAccess_forUnauthorizedDemographicAcrossStatusPaths() {
            assertThatThrownBy(() -> service.drugs("all", 6))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.drugs("current", 6))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.drugs("archived", 6))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> service.drugs("longterm", 6))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    /** Tests for add drug operations. */
    @Nested
    @DisplayName("Add drug")
    class AddDrug {

        @Test
        @DisplayName("should succeed with valid input")
        void shouldSucceed_withValidInput() {
            DrugTo1 t = createTestTransferObject();
            DrugResponse resp = service.addDrug(t, 1);
            assertThat(resp.isSuccess()).isTrue();
        }

        @Test
        @DisplayName("should deny access when demographic exceeds privilege limit")
        void shouldDenyAccess_whenDemographicExceedsPrivilegeLimit() {
            DrugTo1 t = createTestTransferObject();
            assertThatThrownBy(() -> service.addDrug(t, 10))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("should fail when drug ID causes manager to reject")
        void shouldFail_whenDrugIdCausesManagerToReject() {
            DrugTo1 t = createTestTransferObject();
            t.setDrugId(2);
            DrugResponse resp = service.addDrug(t, 1);
            assertThat(resp.isSuccess()).isFalse();
        }

        @Test
        @DisplayName("should handle conversion exception for invalid transfer object")
        void shouldHandleConversionException_forInvalidTransferObject() {
            DrugTo1 t = createTestTransferObject();
            t.setDrugId(3);
            DrugResponse resp = service.addDrug(t, 1);
            assertThat(resp.isSuccess()).isFalse();
        }
    }

    /** Tests for update drug operations. */
    @Nested
    @DisplayName("Update drug")
    class UpdateDrug {

        @Test
        @DisplayName("should succeed with valid drug ID")
        void shouldSucceed_withValidDrugId() {
            DrugTo1 t = createTestTransferObject();
            t.setDrugId(1);
            DrugResponse r = service.updateDrug(t, 1);
            assertThat(r).isNotNull();
            assertThat(r.isSuccess()).isTrue();
            assertThat(r.getDrug()).isNotNull();
            assertThat(r.getDrug().getGenericName()).isEqualTo("bangbar");
        }

        @Test
        @DisplayName("should deny access when demographic exceeds privilege limit")
        void shouldDenyAccess_whenDemographicExceedsPrivilegeLimit() {
            DrugTo1 t = createTestTransferObject();
            assertThatThrownBy(() -> service.updateDrug(t, 6))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("should return unsuccessful response for invalid drug ID")
        void shouldReturnUnsuccessful_forInvalidDrugId() {
            DrugTo1 t = createTestTransferObject();
            t.setDrugId(2);
            DrugResponse r = service.updateDrug(t, 1);
            assertThat(r).isNotNull();
            assertThat(r.isSuccess()).isFalse();
            assertThat(r.getDrug()).isNull();
        }

        @Test
        @DisplayName("should handle poorly formed transfer object gracefully")
        void shouldHandlePoorlyFormedTransferObject_gracefully() {
            DrugTo1 t = createTestTransferObject();
            t.setDuration(null);
            DrugResponse r = service.updateDrug(t, 1);
            assertThat(r).isNotNull();
        }
    }

    /** Tests for discontinue drug operations. */
    @Nested
    @DisplayName("Discontinue drug")
    class DiscontinueDrug {

        @Test
        void shouldPreserveStorageErrorsAndReportWriteConflicts_whenDiscontinuationFails() {
            service.rxManager = org.mockito.Mockito.mock(RxManager.class);
            var storageFailure = new jakarta.persistence.PersistenceException("storage unavailable");
            var concurrentWrite = new jakarta.persistence.PersistenceException(
                    new java.sql.SQLException("transaction rolled back", "40001", 1213));
            org.mockito.Mockito.when(service.rxManager.discontinue(clinician, 2, 1, "other"))
                    .thenThrow(storageFailure, concurrentWrite);

            assertThatThrownBy(() -> service.discontinueDrug(2, "other", 1)).isSameAs(storageFailure);
            assertThatThrownBy(() -> service.discontinueDrug(2, "other", 1))
                    .isInstanceOf(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict.class);
        }

        @Test
        @DisplayName("should succeed with valid drug and demographic IDs")
        void shouldSucceed_withValidIds() {
            RestResponse<String> r = service.discontinueDrug(1, "deleted", 1);
            assertThat(r).isNotNull();
            assertThat(r.getStatus()).isEqualTo(io.github.carlos_emr.carlos.webserv.rest.to.GenericRestResponse.ResponseStatus.SUCCESS);
        }

        @Test
        @DisplayName("should fail when drug or demographic ID is invalid")
        void shouldFail_whenIdsAreInvalid() {
            RestResponse<String> r = service.discontinueDrug(2, "delete", 1);
            assertThat(r).isNotNull();
            assertThat(r.getStatus()).isEqualTo(io.github.carlos_emr.carlos.webserv.rest.to.GenericRestResponse.ResponseStatus.ERROR);
        }

        @Test
        @DisplayName("should deny access for unauthorized demographic")
        void shouldDenyAccess_forUnauthorizedDemographic() {
            assertThatThrownBy(() -> service.discontinueDrug(1, "delete", 20))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    /** Tests for prescribe operations. */
    @Nested
    @DisplayName("Prescribe")
    class Prescribe {

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
        void shouldPreserveFailureResponse_afterTransactionalWriteFailure(boolean nestedRollback) {
            service.rxManager = new MockRxManager(RxWebServiceUnitTest.this) {
                @Override
                public PrescriptionDrugs prescribe(LoggedInInfo info, List<Drug> drugs, Integer demoNo) {
                    if (nestedRollback) throw new org.springframework.transaction.UnexpectedRollbackException("rolled back");
                    throw new io.github.carlos_emr.carlos.managers.PrescriptionWriteException();
                }
            };
            PrescriptionResponse response = service.prescribe(List.of(createTestTransferObject()), 1);
            assertThat(response.isSuccess()).isFalse();
            assertThat(response.getMessage()).isEqualTo("Failed to prescribe drugs");
        }

        @Test
        @DisplayName("should succeed with single valid drug")
        void shouldSucceed_withSingleValidDrug() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            toPrescribe.add(createTestTransferObject());
            PrescriptionResponse resp = service.prescribe(toPrescribe, 1);
            assertThat(resp.isSuccess()).isTrue();
            assertThat(resp.getDrugs()).isNotNull().hasSize(1);
            assertThat(resp.getDrugs().get(0).getDemographicNo()).isEqualTo(1);
            assertThat(resp.getDrugs().get(0).getBrandName()).isEqualTo("foobar");
            assertThat(resp.getPrescription()).isNotNull();
            assertThat(resp.getPrescription().getProviderNo()).isEqualTo(1);
            assertThat(resp.getPrescription().getDemographicNo()).isEqualTo(1);
            assertThat(resp.getPrescription().getTextView()).isEqualTo("SOME TEXT");
        }

        @Test
        @DisplayName("should succeed with multiple drugs")
        void shouldSucceed_withMultipleDrugs() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            toPrescribe.add(createTestTransferObject());
            toPrescribe.add(createTestTransferObject());
            PrescriptionResponse resp = service.prescribe(toPrescribe, 1);
            assertThat(resp.isSuccess()).isTrue();
            assertThat(resp.getDrugs()).hasSize(2);
            assertThat(resp.getPrescription()).isNotNull();
            assertThat(resp.getPrescription().getProviderNo()).isEqualTo(1);
            assertThat(resp.getPrescription().getDemographicNo()).isEqualTo(1);
            assertThat(resp.getPrescription().getTextView()).isEqualTo("SOME TEXT");
        }

        @Test
        @DisplayName("should fail for empty drug list")
        void shouldFail_forEmptyDrugList() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            PrescriptionResponse resp = service.prescribe(toPrescribe, 1);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getMessage()).isNotNull();
        }

        @Test
        @DisplayName("should handle failed conversion gracefully")
        void shouldHandleFailedConversion_gracefully() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            toPrescribe.add(createTestTransferObject());
            toPrescribe.get(0).setDrugId(5);
            PrescriptionResponse resp = service.prescribe(toPrescribe, 1);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getMessage()).isNotNull();
        }

        @Test
        @DisplayName("should deny access for unauthorized demographic")
        void shouldDenyAccess_forUnauthorizedDemographic() {
            assertThatThrownBy(() -> service.prescribe(null, 20))
                    .isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("should handle null drug list parameter")
        void shouldHandleNullDrugList_gracefully() {
            PrescriptionResponse resp = service.prescribe(null, 1);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getMessage()).isNotNull();
        }

        @Test
        @DisplayName("should handle invalid negative demographic parameter")
        void shouldHandleInvalidDemographic_whenNegative() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            toPrescribe.add(createTestTransferObject());
            PrescriptionResponse resp = service.prescribe(toPrescribe, -1);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getMessage()).isNotNull();
        }

        @Test
        @DisplayName("should handle failure to create prescription")
        void shouldHandleFailure_toCreatePrescription() {
            List<DrugTo1> toPrescribe = new ArrayList<>();
            toPrescribe.add(createTestTransferObject());
            toPrescribe.get(0).setDrugId(2);
            PrescriptionResponse resp = service.prescribe(toPrescribe, 1);
            assertThat(resp.isSuccess()).isFalse();
            assertThat(resp.getMessage()).isNotNull();
        }
    }

    /** Tests for drug history operations. */
    @Nested
    @DisplayName("Drug history")
    class DrugHistory {

        @Test
        @DisplayName("should return drug history for valid drug ID")
        void shouldReturnHistory_forValidDrugId() {
            DrugSearchResponse resp = service.history(1, 1);
            assertThat(resp).isNotNull();
            assertThat(resp.getContent()).hasSize(1);
        }

        @Test
        void shouldReturnTheProtectedSourceLink_forDetailedHistoryEvenWhenEmpty() {
            org.mockito.Mockito.when(service.legacyProjection.hasMedicationSourceFields(1)).thenReturn(true);
            var message = new org.apache.cxf.message.MessageImpl();
            var exchange = new org.apache.cxf.message.ExchangeImpl();
            exchange.setInMessage(message);
            message.put(org.apache.cxf.message.Message.QUERY_STRING, "includeMedicationDetails=true");
            try (var chain = org.mockito.Mockito.mockStatic(org.apache.cxf.phase.PhaseInterceptorChain.class)) {
                chain.when(org.apache.cxf.phase.PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
                var history = service.history(6, 1);
                assertThat(history.getContent()).isEmpty();
                assertThat(history.getCdsSourceFields()).isEqualTo(
                        "/demographic/cdsSourceFields?demographicNo=1&category=MedicationsAndTreatments");
            }
        }

        @Test
        void shouldRefuseLegacyHistory_beforeLookingUpDrugsWithRetainedSourceFields() {
            service.rxManager = org.mockito.Mockito.mock(RxManager.class);
            org.mockito.Mockito.doThrow(new jakarta.ws.rs.WebApplicationException(409)).when(service.legacyProjection)
                    .requireRestSupported(1, java.util.Set.of("MedicationsAndTreatments"));
            assertThatThrownBy(() -> service.history(6, 1)).isInstanceOfSatisfying(
                    jakarta.ws.rs.WebApplicationException.class, ex -> assertThat(ex.getResponse().getStatus()).isEqualTo(409));
            org.mockito.Mockito.verifyNoInteractions(service.rxManager);
            org.mockito.Mockito.verify(service.legacyProjection).requireRestSupported(1, java.util.Set.of("MedicationsAndTreatments"));
            assertThatThrownBy(() -> service.history(6, 6)).isInstanceOf(AccessDeniedException.class);
            org.mockito.Mockito.verifyNoMoreInteractions(service.legacyProjection);
        }

        @Test
        @DisplayName("should return empty history for unknown drug ID")
        void shouldReturnEmptyHistory_forUnknownDrugId() {
            DrugSearchResponse resp = service.history(6, 1);
            assertThat(resp).isNotNull();
            assertThat(resp.getContent()).isEmpty();
        }

        @Test
        @DisplayName("should deny access for unauthorized demographic")
        void shouldDenyAccess_forUnauthorizedDemographic() {
            assertThatThrownBy(() -> service.history(1, 6))
                    .isInstanceOf(AccessDeniedException.class);
        }
    }

    // ============ MOCK Testing Sub Classes =========

    static class MockRxManager extends RxManagerImpl {

        private final RxWebServiceUnitTest testInstance;
        protected List<Drug> drugs;
        Drug d;

        MockRxManager(RxWebServiceUnitTest testInstance) {
            this.testInstance = testInstance;
            drugs = new ArrayList<>();

            d = new Drug();
            d.setId(1);
            d.setGenericName("ASA");
            d.setBrandName("Aspirin");
            d.setProviderNo("1");
            d.setDuration("28");
            d.setArchived(true);
            d.setArchivedDate(new Date());
            d.setArchivedReason("allergy");
            drugs.add(d);

            d = new Drug();
            d.setId(2);
            d.setGenericName("Acetaminophen");
            d.setBrandName("Tylenol");
            d.setProviderNo("1");
            d.setDuration("28");
            d.setArchived(false);
            drugs.add(d);
        }

        @Override
        public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, String status)
                throws UnsupportedOperationException {
            if (status.equals(RxManager.ALL)) return getAllDrugs(info, demographicNo);
            else if (status.equals(RxManager.CURRENT)) return getCurrentDrugs(info, demographicNo);
            else if (status.equals(RxManager.ARCHIVED)) return getArchivedDrugs(info, demographicNo);
            else return null;
        }

        @Override
        public List<Drug> getDrugs(LoggedInInfo info, int demographicNo, RxStatus status) {
            return switch (status) {
                case ALL -> getAllDrugs(info, demographicNo);
                case CURRENT -> getCurrentDrugs(info, demographicNo);
                case ARCHIVED -> getArchivedDrugs(info, demographicNo);
                case LONGTERM -> getLongTermDrugs(info, demographicNo);
            };
        }

        private List<Drug> getAllDrugs(LoggedInInfo info, int id) {
            return this.drugs;
        }

        private List<Drug> getCurrentDrugs(LoggedInInfo info, int id) {
            List<Drug> toReturn = new ArrayList<>();
            for (Drug d : this.drugs) {
                if (!d.isArchived()) toReturn.add(d);
            }
            return toReturn;
        }

        private List<Drug> getArchivedDrugs(LoggedInInfo info, int id) {
            List<Drug> toReturn = new ArrayList<>();
            for (Drug d : this.drugs) {
                if (d.isArchived()) toReturn.add(d);
            }
            return toReturn;
        }

        @Override
        public List<Drug> getLongTermDrugs(LoggedInInfo info, int demographicNo) {
            Drug longTermDrug = new Drug();
            longTermDrug.setId(3);
            longTermDrug.setGenericName("Metformin");
            longTermDrug.setBrandName("Metformin XR");
            longTermDrug.setProviderNo("1");
            longTermDrug.setDuration("28");
            longTermDrug.setArchived(false);
            longTermDrug.setLongTerm(true);
            return List.of(longTermDrug);
        }

        @Override
        public Drug addDrug(LoggedInInfo info, Drug d) {
            if (d.getId() == 1) return d;
            return null;
        }

        @Override
        public Drug updateDrug(LoggedInInfo info, Drug d) {
            if (d.getId() == 1) return d;
            return null;
        }

        @Override
        public boolean discontinue(LoggedInInfo i, int drugId, int demo, String reason) {
            return drugId == 1 && demo == 1;
        }

        @Override
        public PrescriptionDrugs prescribe(LoggedInInfo info, List<Drug> drugs, Integer demoNo) {
            if (drugs.get(0).getId() > 1) return null;
            Prescription p = new Prescription();
            p.setProviderNo("1");
            p.setDemographicId(1);
            p.setTextView("SOME TEXT");
            return new PrescriptionDrugs(p, drugs);
        }

        @Override
        public List<Drug> getHistory(Integer id, LoggedInInfo info, Integer demographicNo) {
            if (id > 5) {
                return new ArrayList<>();
            } else {
                List<Drug> toReturn = new ArrayList<>();
                Drug d = testInstance.createTestDrug();
                toReturn.add(d);
                return toReturn;
            }
        }
    }

    static class MockDrugConverter extends DrugConverterImpl {

        MockDrugConverter() {
            super();
        }

        @Override
        public Drug getAsDomainObject(LoggedInInfo info, DrugTo1 t) {
            if (t.getDrugId() > 2) {
                throw new ConversionException("Test conversion exception");
            } else {
                return super.getAsDomainObject(info, t);
            }
        }
    }

    /** Mock SecurityInfoManager that returns true for demographicNo < 5. */
    static class TestMockSecurityInfoManager extends SecurityInfoManagerImpl {
        @Override
        public boolean isAllowedAccessToPatientRecord(LoggedInInfo actor, Integer patient) {
            return patient != null && patient > 0;
        }


        @Override
        public boolean hasPrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege, int demographicNo) {
            return demographicNo < 5;
        }
    }

    class TestableRxWebService extends RxWebService {

        TestableRxWebService() {
            super();
            this.legacyProjection = org.mockito.Mockito.mock(
                    io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService.class);
            this.rxManager = new MockRxManager(RxWebServiceUnitTest.this);
            this.drugConverter = new MockDrugConverter();
            this.securityInfoManager = new TestMockSecurityInfoManager();
            this.prescriptionConverter = new PrescriptionConverterImpl();
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return clinician;
        }
    }
}
