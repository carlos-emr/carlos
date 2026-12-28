/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.http.MediaType;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import jakarta.xml.bind.UnmarshalException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PrescriptionConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.DrugResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.DrugXmlContextResolver;

/**
 * Spring MVC servlet endpoint tests for {@link RxWebService}.
 *
 * <p>These tests verify path routing, JSON and XML serialization, and HTTP status codes
 * for the prescription REST endpoints. All dependencies are mocked.</p>
 *
 * @since 2026-03-31
 * @see CarlosRestTestBase
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@DisplayName("RxWebService REST endpoint tests")
class RxWebServiceEndpointTest extends CarlosRestTestBase {

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private RxManager mockRxManager;

    @Mock
    private DrugConverter mockDrugConverter;

    @Mock
    private PrescriptionConverter mockPrescriptionConverter;

    @Mock
    private FavoriteConverter mockFavoriteConverter;

    @Mock
    private DemographicManager mockDemographicManager;

    @Mock
    private PrescriptionManager mockPrescriptionManager;

    private DrugTo1 aspirinTransfer() {
        DrugTo1 drug = new DrugTo1();
        drug.setDrugId(1);
        drug.setBrandName("Aspirin");
        drug.setArchived(false);
        drug.setPrn(false);
        return drug;
    }

    @Override
    protected List<Object> additionalServerProviders() {
        // Match the session application, where medication and lookup DTOs share the drug root.
        try {
            return List.of(new DrugXmlContextResolver());
        } catch (jakarta.xml.bind.JAXBException e) {
            throw new AssertionError(e);
        }
    }

    @Override
    protected List<Object> additionalProviders() {
        return List.of(new AccessDeniedExceptionMapper(),
                new io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.IllegalArgumentExceptionMapper(),
                new io.github.carlos_emr.carlos.webserv.rest.util.RxConcurrencyExceptionMapper());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPreserveAFractionalCourse_whenRenamingACopyOfAnOwnedFavorite(boolean detailed) throws Exception {
        var original = ownedFavoriteForCopy("1.5", "W");

        var get = request().path("/rx/favorites");
        if (detailed) get.query("includeMedicationDetails", "true");
        com.fasterxml.jackson.databind.node.ObjectNode returned;
        try (RestTestResponse read = get.get()) {
            assertThat(read.getStatus()).isEqualTo(200);
            returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(read).at("/drugs/0");
        }
        assertThat(returned.path("duration").asText(null)).isNull();
        returned.put("favoriteName", "Renamed copy");
        try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
            assertThat(write.getStatus()).isEqualTo(200);
        }
        assertCopiedFractionalCourse(original);
        if (detailed) {
            assertThat(returned.path("durationText").asText()).isEqualTo("1.5");
        } else {
            assertThat(returned.has("durationText")).isFalse();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPreserveAFractionalCourse_whenXmlClientCopiesAnOwnedFavorite(boolean detailed) throws Exception {
        var original = ownedFavoriteForCopy("1.5", "W");
        var get = request().path("/rx/favorites").replaceHeader("Accept", "application/xml");
        if (detailed) get.query("includeMedicationDetails", "true");
        org.w3c.dom.Element favorite;
        try (RestTestResponse read = get.get()) {
            assertThat(read.getStatus()).isEqualTo(200);
            assertThat(read.getMediaType().toString()).startsWith("application/xml");
            var document = XmlUtils.toDocument(read.readEntity(String.class));
            favorite = (org.w3c.dom.Element) document.getElementsByTagName("drugs").item(0);
            // The list uses <drugs> for each item. A POST accepts a single <favorite>.
            favorite = (org.w3c.dom.Element) document.renameNode(favorite, null, "favorite");
        }
        assertThat(favorite.getElementsByTagName("duration").getLength()).isZero();
        favorite.getElementsByTagName("favoriteName").item(0).setTextContent("Renamed copy");
        try (RestTestResponse write = request().path("/rx/favorites").replaceHeader("Content-Type", "application/xml")
                .post(XmlUtils.toString(favorite, false))) {
            assertThat(write.getStatus()).isEqualTo(200);
            assertThat(responseJson(write).path("status").asText()).isEqualTo("SUCCESS");
        }
        assertCopiedFractionalCourse(original);
        var durationText = favorite.getElementsByTagName("durationText");
        if (detailed) {
            assertThat(durationText.item(0).getTextContent()).isEqualTo("1.5");
        } else {
            assertThat(durationText.getLength()).isZero();
        }
    }

    @Test
    void shouldPreserveFractionalDispensingQuantity_whenRenamingFromTheDefaultFavoriteResponse() throws Exception {
        var original = ownedFavoriteForCopy("7", "D");
        original.setQuantity("2.5");
        original.setUnitName("mL");
        com.fasterxml.jackson.databind.node.ObjectNode returned;
        try (RestTestResponse read = request().path("/rx/favorites").get()) {
            assertThat(read.getStatus()).isEqualTo(200);
            returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(read).at("/drugs/0");
        }
        assertThat(returned.path("duration").asInt()).isEqualTo(7);
        assertThat(returned.path("quantity").asText(null)).isNull();
        assertThat(returned.has("medicationDetails")).isFalse();
        returned.put("favoriteName", "Renamed copy");
        try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
            assertThat(write.getStatus()).isEqualTo(200);
            assertThat(responseJson(write).path("status").asText()).isEqualTo("SUCCESS");
        }
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
        assertThat(saved.getValue().getQuantity()).isEqualTo("2.5");
        assertThat(saved.getValue().getUnitName()).isEqualTo("mL");
        assertThat(saved.getValue().getName()).isEqualTo("Renamed copy");
        assertThat(saved.getValue().getId()).isNull();
        assertThat(original.getName()).isEqualTo("Original");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldHonorClearedDuration_whenCopyingADetailedFavorite(boolean clearUnit) throws Exception {
        var original = ownedFavoriteForCopy("1.5", "W");
        original.setQuantity("2.5");
        original.setUnitName("mL");
        com.fasterxml.jackson.databind.node.ObjectNode returned;
        try (RestTestResponse get = request().path("/rx/favorites").query("includeMedicationDetails", "true").get()) {
            returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(get).at("/drugs/0");
        }
        assertThat(returned.path("durationText").asText()).isEqualTo("1.5");
        returned.putNull("durationText");
        if (clearUnit) returned.putNull("durationUnit");
        returned.put("favoriteName", "Edited course");
        try (RestTestResponse post = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
            assertThat(post.getStatus()).isEqualTo(200);
            assertThat(responseJson(post).path("status").asText()).isEqualTo("SUCCESS");
        }
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
        assertThat(saved.getValue().getDuration()).isNull();
        assertThat(saved.getValue().getDurationUnit()).isEqualTo(clearUnit ? null : "W");
        assertThat(saved.getValue().getQuantity()).isEqualTo("2.5");
        assertThat(saved.getValue().getUnitName()).isEqualTo("mL");
        assertThat(original.getDuration()).isEqualTo("1.5");
    }

    @Test
    void shouldPreserveUnexposedFields_whenRenamingAnOwnedWholeQuantityFavorite() throws Exception {
        var original = ownedFavoriteForCopy("7", "D");
        original.setQuantity("30");
        original.setUnitName("mL");
        original.setMedicationComponents("[{\"name\":\"Synthetic A\",\"strength\":\"2\",\"unit\":\"mg\"}]");
        com.fasterxml.jackson.databind.node.ObjectNode returned;
        try (RestTestResponse get = request().path("/rx/favorites").get()) {
            returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(get).at("/drugs/0");
        }
        assertThat(returned.path("quantity").asInt()).isEqualTo(30);
        assertThat(returned.has("medicationDetails")).isFalse();
        returned.put("favoriteName", "New label");
        try (RestTestResponse post = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
            assertThat(post.getStatus()).isEqualTo(200);
            assertThat(responseJson(post).path("status").asText()).isEqualTo("SUCCESS");
        }
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
        assertThat(saved.getValue().getQuantity()).isEqualTo("30");
        assertThat(saved.getValue().getUnitName()).isEqualTo("mL");
        assertThat(saved.getValue().getMedicationComponents()).isEqualTo(original.getMedicationComponents());
        assertThat(saved.getValue().getName()).isEqualTo("New label");
        assertThat(saved.getValue().getId()).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"amount only", "changed product", "embedded unit", "written quantity"})
    void shouldKeepTheDispensingUnitAndIngredients_whenEditingOnlyTheLegacyFavoriteAmount(String scenario) throws Exception {
        var source = ownedFavoriteForCopy("7", "D");
        source.setQuantity("embedded unit".equals(scenario) ? "2.5 mL" : "2.5");
        source.setUnitName("embedded unit".equals(scenario) ? null : "mL");
        source.setMedicationComponents("[{\"name\":\"Synthetic A\",\"strength\":\"2\",\"unit\":\"mg\"}]");
        if ("written quantity".equals(scenario)) {
            source.setSpecial("Take as directed\nQty:2.5 mL Repeats:0");
            source.setRecordedRepeat(0);
        }
        com.fasterxml.jackson.databind.node.ObjectNode returned;
        try (RestTestResponse get = request().path("/rx/favorites").get()) {
            assertThat(get.getStatus()).isEqualTo(200);
            returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(get).at("/drugs/0");
        }
        assertThat(returned.path("quantity").asText(null)).isNull();
        assertThat(returned.has("medicationDetails")).isFalse();
        returned.put("quantity", 3);
        if ("changed product".equals(scenario)) returned.put("brandName", "Another product");
        try (RestTestResponse post = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
            if (!"amount only".equals(scenario)) {
                assertThat(post.getStatus()).isEqualTo(400);
                org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).addFavorite(any());
                return;
            }
            assertThat(post.getStatus()).isEqualTo(200);
            assertThat(responseJson(post).path("status").asText()).isEqualTo("SUCCESS");
        }
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
        assertThat(saved.getValue().getQuantity()).isEqualTo("3");
        assertThat(saved.getValue().getUnitName()).isEqualTo("mL");
        assertThat(saved.getValue().getMedicationComponents()).isEqualTo(source.getMedicationComponents());
        assertThat(saved.getValue().getId()).isNull();
        assertThat(source.getQuantity()).isEqualTo("2.5");
    }

    private Favorite ownedFavoriteForCopy(String duration, String durationUnit) throws Exception {
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FavoriteDao.class);
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverterImpl(dao);
        var original = new Favorite();
        original.setId(77);
        original.setProviderNo("999998");
        original.setName("Original");
        original.setBn("Synthetic medication");
        original.setTakeMin(1f);
        original.setTakeMax(1f);
        original.setDuration(duration);
        original.setDurationUnit(durationUnit);
        when(dao.find(original.getId())).thenReturn(original);
        when(mockRxManager.getFavorites("999998")).thenReturn(List.of(original));
        when(mockFavoriteConverter.getAllAsTransferObjects(any(), any())).thenAnswer(call ->
                converter.getAllAsTransferObjects(call.getArgument(0), call.getArgument(1)));
        when(mockFavoriteConverter.getAsDomainObject(any(), any())).thenAnswer(call ->
                converter.getAsDomainObject(call.getArgument(0), call.getArgument(1)));
        when(mockRxManager.addFavorite(any())).thenReturn(true);
        return original;
    }

    private void assertCopiedFractionalCourse(Favorite original) {
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
        assertThat(saved.getValue().getDuration()).isEqualTo("1.5");
        assertThat(saved.getValue().getDurationUnit()).isEqualTo("W");
        assertThat(saved.getValue().getName()).isEqualTo("Renamed copy");
        assertThat(saved.getValue().getId()).isNull();
        assertThat(original.getName()).isEqualTo("Original");
    }

    @Test
    void shouldRequireIngredientReconciliation_beforeWritingADetailedPrescription() {
        assertIngredientConflictBeforeWrite("mg", "mg", "mg");
    }

    @Test
    void shouldRejectAConflictingConcentration_whenOnlyTheRatioSeparatorSpacingDiffers() {
        assertIngredientConflictBeforeWrite("mg / 5 mL", "mg/5 mL", null);
    }

    private void assertIngredientConflictBeforeWrite(String productUnit, String ingredientUnit, String legacyUnit) {
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenAnswer(call ->
                converter.getAsDomainObject(call.getArgument(0), call.getArgument(1)));
        var transfer = aspirinTransfer();
        transfer.setForm("Tablet");
        transfer.setArchived(false);
        transfer.setPrn(false);
        transfer.setStrength(5f);
        transfer.setStrengthUnit(legacyUnit);
        var details = new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails();
        details.setDosageText("5 " + productUnit);
        details.setComponents(List.of(new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.Component(
                "Synthetic ingredient", "50", ingredientUnit)));
        transfer.setMedicationDetails(details);
        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(transfer))) {
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).at("/code").asText()).isEqualTo("VALIDATION_ERROR");
        }
        org.mockito.Mockito.verifyNoInteractions(mockRxManager);
    }

    @Test
    void shouldReturnClientSafeValidationErrorsBeforeWritingDrugsOrFavorites() throws Exception {
        var oversized = new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.FieldCapacityException();
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenThrow(oversized);
        when(mockFavoriteConverter.getAsDomainObject(any(), any()))
                .thenThrow(new IllegalArgumentException("unpublished conflicting medication text"));
        try (RestTestResponse drug = request().path("/rx/new").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()));
             RestTestResponse favorite = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(
                     new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1()))) {
            assertThat(drug.getStatus()).isEqualTo(400);
            assertThat(responseJson(drug).at("/code").asText()).isEqualTo("RX_FIELD_TOO_LONG");
            assertThat(favorite.getStatus()).isEqualTo(400);
            var error = responseJson(favorite);
            assertThat(error.at("/code").asText()).isEqualTo("VALIDATION_ERROR");
            assertThat(error.toString()).doesNotContain("unpublished");
        }
        org.mockito.Mockito.verifyNoInteractions(mockRxManager);
    }

    @Test
    void shouldReturn403_whenDrugListReadIsDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), eq(100))).thenReturn(false);
        try (RestTestResponse response = request().path("/rx/drugs/all/100").get()) {
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.readEntity(String.class)).contains("\"code\":\"ACCESS_DENIED\"").doesNotContain("100");
        }
        org.mockito.Mockito.verifyNoInteractions(mockRxManager, mockDrugConverter);
    }

    @Test
    void shouldReturn403_beforeRecordingAPrescriptionPrint() {
        var prescription = new io.github.carlos_emr.carlos.commn.model.Prescription();
        prescription.setDemographicId(100);
        when(mockPrescriptionManager.getPrescription(any(), eq(7))).thenReturn(prescription);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), eq(100))).thenReturn(false);
        try (RestTestResponse response = request().path("/rx/recordPrescriptionPrint/7").post(null)) {
            assertThat(response.getStatus()).isEqualTo(403);
        }
        org.mockito.Mockito.verify(mockPrescriptionManager, org.mockito.Mockito.never()).print(any(), anyInt());
    }

    @Test
    void shouldReturnConflict_whenRxUpdateSourceIsStale() throws Exception {
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.updateDrug(any(), any())).thenThrow(new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict());
        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(responseJson(response).at("/error").asText()).isEqualTo("RX_SOURCE_CHANGED");
        }
    }

    @Test
    void shouldUseTheAuthorizedQueryPatient_whenTheBodyOmitsItsPatient() throws Exception {
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
            assertThat(response.getStatus()).isEqualTo(200);
        }
        var transfer = org.mockito.ArgumentCaptor.forClass(DrugTo1.class);
        org.mockito.Mockito.verify(mockDrugConverter).getAsDomainObject(any(), transfer.capture());
        assertThat(transfer.getValue().getDemographicNo()).isEqualTo(100);
    }

    @Test
    void shouldRejectAnUnidentifiedPatient_beforeConvertingOrWritingTheMedication() {
        var transfer = aspirinTransfer();
        transfer.setDemographicNo(null);
        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "0")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(transfer))) {
            assertThat(response.getStatus()).isEqualTo(400);
        }
        org.mockito.Mockito.verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    @Test
    void shouldRejectTheWholePrescription_whenOneMedicationInTheRequestIsNull() {
        var transfers = java.util.Arrays.asList(aspirinTransfer(), null);
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(transfers))) {
            assertThat(response.getStatus()).isEqualTo(400);
        }
        org.mockito.Mockito.verifyNoInteractions(mockRxManager, mockDrugConverter);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<drugs><drug><drugId>21</drugId></drug><drug><drugId>34</drugId></drug></drugs>",
            """
            <collectionWrapper xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                <drug xsi:nil="false"><drugId>21</drugId></drug>
                <!-- second item -->
                <drug xsi:nil="0"><drugId>34</drugId></drug>
            </collectionWrapper>
            """
    })
    void shouldPrescribeBothDrugsInOrder_whenPostingWrappedXml(String xml) throws Exception {
        var first = new Drug();
        first.setId(21);
        var second = new Drug();
        second.setId(34);
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(first, second);
        var drugs = List.of(first, second);
        when(mockRxManager.prescribe(any(), eq(drugs), eq(100))).thenReturn(new RxManager.PrescriptionDrugs(null, drugs));

        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .type(MediaType.APPLICATION_XML_VALUE).post(xml)) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).at("/success").asBoolean()).isTrue();
        }
        var transfer = org.mockito.ArgumentCaptor.forClass(DrugTo1.class);
        org.mockito.Mockito.verify(mockDrugConverter, org.mockito.Mockito.times(2)).getAsDomainObject(any(), transfer.capture());
        assertThat(transfer.getAllValues()).extracting(DrugTo1::getDrugId).containsExactly(21, 34);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "<drugs><drug/><favorite/></drugs>",
            "<drugs><drug/></drugs><other/>",
            "<drugs><drug/>unexpected text</drugs>",
            "<drugs><drug/><![CDATA[wrong]]><drug/></drugs>",
            "<drugs xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'><drug/><drug xsi:nil='true'/></drugs>",
            "<drugs xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'><drug/><drug xsi:nil='1'/></drugs>"
    })
    void shouldRejectInvalidXmlBatch_beforeConvertingOrWritingAnyDrug(String xml) {
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .type(MediaType.APPLICATION_XML_VALUE).post(xml)) {
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(responseJson(response).path("code").asText()).isEqualTo("VALIDATION_ERROR");
        }
        verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    @Test
    void shouldKeepBusinessValidation_whenXmlContainsAnEmptyList() {
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .type(MediaType.APPLICATION_XML_VALUE).post("<drugs/>")) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).path("success").asBoolean(true)).isFalse();
        }
        verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    @Test
    void shouldEnforceXmlDepthLimit_insideLaterPrescriptionItems() {
        String xml = "<drugs><drug/><drug>" + "<a>".repeat(101) + "</a>".repeat(101) + "</drug></drugs>";
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .type(MediaType.APPLICATION_XML_VALUE).post(xml)) {
            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(responseJson(response).path("code").asText()).isEqualTo("PAYLOAD_TOO_LARGE");
        }
        verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    @Test
    void shouldRejectAMismatchedPatient_beforeConvertingOrWritingTheMedication() {
        var wrongPatient = aspirinTransfer();
        wrongPatient.setDemographicNo(101);
        for (String route : List.of("update", "prescribe")) {
            Object body = "update".equals(route) ? wrongPatient : List.of(wrongPatient);
            try (RestTestResponse response = request().path("/rx/" + route).query("demographicNo", "100")
                    .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(body))) {
                assertThat(response.getStatus()).as(route).isEqualTo(400);
            }
        }
        org.mockito.Mockito.verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    @Test
    void shouldReturnConflict_whenDiscontinuationRacesAnotherWriter() throws Exception {
        when(mockRxManager.discontinue(any(), eq(1), eq(100), eq("other")))
                .thenThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(Drug.class, 1));
        try (RestTestResponse response = request().path("/rx/discontinue").query("demographicNo", "100").query("drugId", "1")
                .query("reason", "other").post(null)) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(responseJson(response).get("error").asText()).isEqualTo("RX_SOURCE_CHANGED");
        }
    }

    @Test
    void shouldReturnConflict_whenRxUpdateHasOptimisticFailure() throws Exception {
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.updateDrug(any(), any())).thenThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(Drug.class, 1));
        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(responseJson(response).at("/error").asText()).isEqualTo("RX_SOURCE_CHANGED");
        }
    }

    private static Stream<Arguments> replacementsWithoutRequiredFlags() {
        return Stream.of(
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, "null", "archived, prn"),
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"instructions":"synthetic private text"}
                        """, "archived, prn"),
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"archived":false}
                        """, "prn"),
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"prn":false}
                        """, "archived"),
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"archived":null,"prn":true}
                        """, "archived"),
                Arguments.of(MediaType.APPLICATION_XML_VALUE,
                        "<drug><instructions>synthetic private text</instructions></drug>", "archived, prn"),
                Arguments.of(MediaType.APPLICATION_XML_VALUE, "<drug><archived>false</archived></drug>", "prn"),
                Arguments.of(MediaType.APPLICATION_XML_VALUE, """
                        <drug xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                          <archived xsi:nil="true"/><prn>true</prn>
                        </drug>""", "archived"),
                Arguments.of(MediaType.APPLICATION_XML_VALUE, """
                        <drug xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                          <archived>false</archived><prn xsi:nil="true"/>
                        </drug>""", "prn"),
                Arguments.of(MediaType.APPLICATION_XML_VALUE, "<drug><prn>false</prn></drug>", "archived"));
    }

    @Test
    void shouldBindTheDrugRootToTheMedication_whenTheSessionAlsoPublishesDrugLookup() throws Exception {
        var resolver = new DrugXmlContextResolver();
        var reader = resolver.getContext(DrugTo1.class).createUnmarshaller();
        var medication = (DrugTo1) reader.unmarshal(new StringReader(
                "<drug><drugId>73</drugId><archived>false</archived></drug>"));
        assertThat(medication.getDrugId()).isEqualTo(73);
        assertThat(medication.isArchived()).isFalse();
        assertThat(medication.isPrn()).isNull();
        assertThat(resolver.getContext(DrugSearchTo1.class)).isNull();
        assertThatThrownBy(() -> reader.unmarshal(new StringReader("<unexpected/>")))
                .isInstanceOf(UnmarshalException.class);
    }

    @ParameterizedTest
    @MethodSource("replacementsWithoutRequiredFlags")
    void shouldRejectUpdateBeforeConversion_whenRequiredFlagsAreMissing(String mediaType, String body, String fields) {
        try (LogCapture logs = LogCapture.forLogger(RxWebService.class);
             RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                     .type(mediaType).replaceHeader("Accept", mediaType).post(body)) {
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getMediaType().isCompatibleWith(MediaType.parseMediaType(mediaType))).isTrue();
            DrugResponse failure = response.readEntity(DrugResponse.class);
            assertThat(failure.isSuccess()).isFalse();
            assertThat(failure.getMessage()).isEqualTo("Missing required boolean fields: " + fields);
            assertThat(failure.getDrug()).isNull();
            assertThat(logs.events()).isEmpty();
        }
        verifyNoInteractions(mockDrugConverter, mockRxManager);
    }

    private static Stream<Arguments> replacementsWithRequiredFlags() {
        return Stream.of(
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"drugId":1,"archived":false,"prn":true}
                        """, false, true),
                Arguments.of(MediaType.APPLICATION_JSON_VALUE, """
                        {"drugId":1,"archived":true,"prn":false}
                        """, true, false),
                Arguments.of(MediaType.APPLICATION_XML_VALUE,
                        "<drug><drugId>1</drugId><archived>false</archived><prn>true</prn></drug>", false, true),
                Arguments.of(MediaType.APPLICATION_XML_VALUE,
                        "<drug><drugId>1</drugId><archived>true</archived><prn>false</prn></drug>", true, false));
    }

    @ParameterizedTest
    @MethodSource("replacementsWithRequiredFlags")
    void shouldPassExplicitBooleanFlagsToConversion_whenReplacingAMedication(String mediaType, String body,
                                                                             boolean archived, boolean prn) throws Exception {
        Drug replacement = new Drug();
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenAnswer(invocation -> {
            DrugTo1 input = invocation.getArgument(1);
            assertThat(input.isArchived()).isEqualTo(archived);
            assertThat(input.isPrn()).isEqualTo(prn);
            return replacement;
        });
        when(mockRxManager.updateDrug(any(), eq(replacement))).thenReturn(replacement);
        when(mockDrugConverter.getAsTransferObject(any(), eq(replacement))).thenReturn(aspirinTransfer());

        try (RestTestResponse response = request().path("/rx/update").query("demographicNo", "100")
                .type(mediaType).replaceHeader("Accept", mediaType).post(body)) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getMediaType().isCompatibleWith(MediaType.parseMediaType(mediaType))).isTrue();
            DrugResponse success = response.readEntity(DrugResponse.class);
            assertThat(success.isSuccess()).isTrue();
            assertThat(success.getDrug().getDrugId()).isEqualTo(1);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1020, 1205, 1213})
    void shouldReturnConflict_whenTheDatabaseConflictIsWrappedByRollback(int code) throws Exception {
        var rolledBack = new org.springframework.transaction.UnexpectedRollbackException("transaction rolled back",
                new jakarta.persistence.PersistenceException(new java.sql.SQLException("concurrent write", "HY000", code)));
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.prescribe(any(), any(), any())).thenThrow(rolledBack);
        when(mockRxManager.updateDrug(any(), any())).thenThrow(rolledBack);
        try (RestTestResponse update = request().path("/rx/update").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()));
             RestTestResponse batch = request().path("/rx/prescribe").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(List.of(aspirinTransfer())))) {
            for (var response : List.of(update, batch)) {
                assertThat(response.getStatus()).isEqualTo(409);
                assertThat(responseJson(response).at("/error").asText()).isEqualTo("RX_SOURCE_CHANGED");
            }
        }
    }

    static java.util.stream.Stream<RuntimeException> uncertainMedicationWrites() {
        return java.util.stream.Stream.of(
                new jakarta.persistence.PersistenceException("Unable to confirm the write"),
                new org.springframework.dao.DataAccessResourceFailureException("Database unavailable"),
                new org.springframework.transaction.TransactionSystemException("Commit acknowledgement unavailable"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("uncertainMedicationWrites")
    void shouldTellTheClientToCheckTheChart_whenCreationCannotBeConfirmed(RuntimeException failure) throws Exception {
        var drug = new Drug();
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(drug);
        when(mockRxManager.addDrug(any(), eq(drug))).thenThrow(failure);
        try (RestTestResponse response = request().path("/rx/new").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
            assertThat(response.getStatus()).isEqualTo(500);
            var json = responseJson(response);
            assertThat(json.at("/success")).isEqualTo(com.fasterxml.jackson.databind.node.BooleanNode.FALSE);
            assertThat(json.at("/message").asText())
                    .isEqualTo("Could not confirm the medication save. Review the chart before retrying.");
        }
        org.mockito.Mockito.verify(mockRxManager).addDrug(any(), eq(drug));
    }

    @Test
    void shouldReturnConflict_whenRxPrescribeSourceIsStale() throws Exception {
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.prescribe(any(), any(), any())).thenThrow(new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict());
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(List.of(aspirinTransfer())))) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(responseJson(response).at("/error").asText()).isEqualTo("RX_SOURCE_CHANGED");
        }
    }

    @Test
    void shouldExplainWrittenDispensingConflicts_whenUpdatingOrPrescribing() throws Exception {
        var conflict = io.github.carlos_emr.carlos.managers.PrescriptionWriteException.dispensingReconciliationRequired();
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.updateDrug(any(), any())).thenThrow(conflict);
        when(mockRxManager.prescribe(any(), any(), any())).thenThrow(conflict);
        for (String route : List.of("update", "prescribe")) {
            Object body = route.equals("update") ? aspirinTransfer() : List.of(aspirinTransfer());
            try (RestTestResponse response = request().path("/rx/" + route).query("demographicNo", "100")
                    .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(body))) {
                assertThat(response.getStatus()).isEqualTo(200);
                var json = responseJson(response);
                assertThat(json.at("/success")).isEqualTo(com.fasterxml.jackson.databind.node.BooleanNode.FALSE);
                assertThat(json.at("/message").asText()).contains("written dispensing instructions");
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"update,json", "update,xml", "new,json", "new,xml"})
    void shouldRefuseAnUnchangedRenewal_whenSingleDrugWriteReceivesItsPrompt(String route, String format) throws Exception {
        var source = new Drug();
        source.setId(1);
        source.setDemographicId(100);
        source.setProviderNo("999998");
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false);
        source.setNonAuthoritative(false);
        source.setNoSubs(false);
        source.setTakeMin(1f);
        source.setTakeMax(1f);
        source.setGenericName("Synthetic medication");
        source.setSpecial("Take as directed");
        // The saved end is still usable on a historical edit. A new draft must ask for its own end.
        source.setEndDate(org.apache.commons.lang3.time.DateUtils.addDays(new java.util.Date(), 30));
        when(mockRxManager.getDrug(any(), eq(1))).thenReturn(source);
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        when(mockDrugConverter.getImportedMedication(source)).thenReturn(converter.getImportedMedication(source));
        DrugTo1 draft;
        String prompt;
        try (RestTestResponse read = request().path("/rx/drug/1").query("includeMedicationDetails", true)
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(""))) {
            assertThat(read.getStatus()).isEqualTo(200);
            var body = responseJson(read);
            assertThat(body.at("/drug/medicationDetails/endDateRequired").booleanValue()).isTrue();
            prompt = body.at("/message").textValue();
            draft = io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers.oauthSurface()
                    .treeToValue(body.at("/drug"), DrugTo1.class);
        }
        var entity = "xml".equals(format) ? io.github.carlos_emr.carlos.test.base.RestTestEntity.xml(draft) : io.github.carlos_emr.carlos.test.base.RestTestEntity.json(draft);
        try (RestTestResponse refusal = request().path("/rx/" + route).query("demographicNo", 100).post(entity)) {
            assertThat(refusal.getStatus()).isEqualTo(200);
            var body = responseJson(refusal);
            assertThat(body.at("/success")).isEqualTo(com.fasterxml.jackson.databind.node.BooleanNode.FALSE);
            assertThat(body.at("/message").textValue()).isEqualTo(prompt);
            assertThat(body.path("drug").asText(null)).isNull();
        }
        org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).updateDrug(any(), any());
        org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).addDrug(any(), any());
        org.mockito.Mockito.verify(mockDrugConverter, org.mockito.Mockito.never()).getAsDomainObject(any(), any());
    }

    @Test
    void shouldReturnJsonFailure_whenPrescriptionWriteRollsBack() throws Exception {
        when(mockDrugConverter.getAsDomainObject(any(), any())).thenReturn(new Drug());
        when(mockRxManager.prescribe(any(), any(), any())).thenThrow(new io.github.carlos_emr.carlos.managers.PrescriptionWriteException());
        try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(List.of(aspirinTransfer())))) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(responseJson(response).at("/success").asBoolean()).isFalse();
        }
    }

    @Test
    void shouldRejectInvalidVersionPreference_beforeAnyPrescriptionWrite() {
        for (String invalid : List.of("1", "fal\u017fe", " true", "false ")) {
            try (RestTestResponse response = request().path("/rx/prescribe").query("demographicNo", "100")
                    .query("includeRowVersion", invalid).post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(List.of(aspirinTransfer())))) {
                assertThat(response.getStatus()).isEqualTo(400);
            }
        }
        org.mockito.Mockito.verifyNoInteractions(mockRxManager, mockDrugConverter);
    }

    @Override
    protected Object getServiceBean() {
        RxWebService service = new RxWebService();
        injectDependency(service, "legacyProjection", org.mockito.Mockito.mock(
                io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService.class));
        injectDependency(service, "securityInfoManager", mockSecurityInfoManager);
        org.mockito.Mockito.lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        injectDependency(service, "rxManager", mockRxManager);
        injectDependency(service, "drugConverter", mockDrugConverter);
        injectDependency(service, "prescriptionConverter", mockPrescriptionConverter);
        injectDependency(service, "favoriteConverter", mockFavoriteConverter);
        injectDependency(service, "demographicManager", mockDemographicManager);
        injectDependency(service, "prescriptionManager", mockPrescriptionManager);
        return service;
    }

    @BeforeEach
    void setUpSecurity() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), anyInt()))
            .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), anyInt()))
            .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), org.mockito.ArgumentMatchers.isNull()))
            .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), org.mockito.ArgumentMatchers.isNull()))
            .thenReturn(true);
        Provider testProvider = new Provider();
        testProvider.setProviderNo("999998");
        when(mockLoggedInInfo.getLoggedInProvider()).thenReturn(testProvider);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
    }

    @Nested
    @DisplayName("GET /rx/drugs/all/{demographicNo}")
    class GetAllDrugs {

        @Test
        void shouldIncludeVersions_whenRequestedInTheCurrentCxfRequest() {
            Drug drug = new Drug(); drug.setId(1); drug.setRowVersion(23L);
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), eq(io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus.ALL))).thenReturn(List.of(drug));
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                    .thenAnswer(invocation -> List.of(aspirinTransfer()));
            try (RestTestResponse response = request().path("/rx/drugs/all/1").get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(responseJson(response).at("/drug/0/rowVersion").isMissingNode()).isTrue();
            }
            try (RestTestResponse response = request().path("/rx/drugs/all/1").query("includeRowVersion", "TRUE").get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                var token = responseJson(response).at("/drug/0/rowVersion");
                assertThat(token.isIntegralNumber()).isTrue();
                assertThat(token.longValue()).isEqualTo(23L);
            }
            try (RestTestResponse response = request().path("/rx/drugs/all/1").query("includeRowVersion", "false").get()) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(responseJson(response).at("/drug/0/rowVersion").isMissingNode()).isTrue();
            }
        }

        @Test
        @DisplayName("should return 200 with drug list")
        void shouldReturn200_whenDrugsExist() throws Exception {
            Drug drug = new Drug();
            drug.setId(1);
            drug.setBrandName("Aspirin");
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), eq(RxManager.ALL)))
                .thenReturn(List.of(drug));

            DrugTo1 drugTo = new DrugTo1();
            drugTo.setDrugId(1);
            drugTo.setBrandName("Aspirin");
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(List.of(drugTo));

            RestTestResponse response = request().path("/rx/drugs/all/1").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(1);
            assertThat(wireJson.at("/drug/0/brandName").textValue()).isEqualTo("Aspirin");
            assertThat(wireJson.at("/drug/0/drugId").intValue()).isEqualTo(1);
            assertThat(wireJson.at("/drug/0/brandName").textValue()).isEqualTo("Aspirin");
        }

        @Test
        @DisplayName("should return 200 with empty list when no drugs")
        void shouldReturn200WithEmptyList_whenNoDrugs() throws Exception {
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(2), eq(RxManager.ALL)))
                .thenReturn(Collections.emptyList());
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/rx/drugs/all/2").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(0);
        }
    }

    @Nested
    @DisplayName("GET /rx/drugs/current/{demographicNo}")
    class GetCurrentDrugs {

        @Test
        @DisplayName("should return 200 with current drugs")
        void shouldReturn200_whenCurrentDrugsExist() throws Exception {
            Drug drug = new Drug();
            drug.setId(1);
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), eq(RxManager.CURRENT)))
                .thenReturn(List.of(drug));
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(List.of(aspirinTransfer()));

            RestTestResponse response = request().path("/rx/drugs/current/1").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(1);
            assertThat(wireJson.at("/drug/0/brandName").textValue()).isEqualTo("Aspirin");
        }
    }

    @Nested
    @DisplayName("GET /rx/drugs/archived/{demographicNo}")
    class GetArchivedDrugs {

        @Test
        @DisplayName("should return 200 with archived drugs")
        void shouldReturn200_whenArchivedDrugsExist() throws Exception {
            Drug drug = new Drug();
            drug.setId(1);
            drug.setArchived(true);
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), eq(RxManager.ARCHIVED)))
                .thenReturn(List.of(drug));
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(List.of(aspirinTransfer()));

            RestTestResponse response = request().path("/rx/drugs/archived/1").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(1);
            assertThat(wireJson.at("/drug/0/brandName").textValue()).isEqualTo("Aspirin");
        }
    }

    @Test
    void shouldReturnNotFound_whenReprescribingAMissingPrescription() {
        when(mockRxManager.getDrug(any(), eq(876))).thenThrow(new io.github.carlos_emr.carlos.managers.RxManager.DrugNotFound());
        try (RestTestResponse result = request().path("/rx/drug/876").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json("{}"))) {
            assertThat(result.getStatus()).isEqualTo(404);
            org.mockito.Mockito.verify(mockRxManager).getDrug(any(), eq(876));
        }
    }

    @Nested
    @DisplayName("GET /rx/history")
    class GetDrugHistory {

        @Test
        @DisplayName("should return 200 with drug history")
        void shouldReturn200_whenHistoryExists() {
            Drug drug = new Drug();
            drug.setId(1);
            when(mockRxManager.getHistory(eq(1), any(LoggedInInfo.class), eq(100)))
                .thenReturn(List.of(drug));
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(List.of(aspirinTransfer()));

            RestTestResponse response = request().path("/rx/history")
                .query("id", 1)
                .query("demographicNo", 100)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            org.mockito.Mockito.verify(mockRxManager).getHistory(eq(1), any(LoggedInInfo.class), eq(100));
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(1);
            assertThat(wireJson.at("/drug/0/brandName").textValue()).isEqualTo("Aspirin");
        }

        @Test
        @DisplayName("should return 200 with empty history when no records")
        void shouldReturn200WithEmpty_whenNoHistory() {
            when(mockRxManager.getHistory(eq(999), any(LoggedInInfo.class), eq(100)))
                .thenReturn(Collections.emptyList());
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                .thenReturn(Collections.emptyList());

            RestTestResponse response = request().path("/rx/history")
                .query("id", 999)
                .query("demographicNo", 100)
                .get();

            assertThat(response.getStatus()).isEqualTo(200);
            org.mockito.Mockito.verify(mockRxManager).getHistory(eq(999), any(LoggedInInfo.class), eq(100));
            var wireJson = responseJson(response);
            assertThat(wireJson.at("/total").intValue()).isEqualTo(0);
            assertThat(wireJson.at("/drug").isArray()).isTrue();
            assertThat(wireJson.at("/drug")).hasSize(0);
        }
    }

    @Nested
    @DisplayName("GET /rx/rxStatus")
    class GetRxStatus {

        @Test
        @DisplayName("should return 200 with status values")
        void shouldReturn200_withStatusValues() {
            RestTestResponse response = request().path("/rx/rxStatus").get();

            assertThat(response.getStatus()).isEqualTo(200);
            var wireJson = responseJson(response);
            assertThat(wireJson.isArray()).isTrue();
            assertThat(wireJson).hasSize(4);
            assertThat(wireJson.at("/0").textValue()).isEqualTo("ALL");
            assertThat(wireJson.at("/1").textValue()).isEqualTo("CURRENT");
        }

        @Test
        @DisplayName("should return 400 when includeMedicationDetails is not true or false")
        void shouldReturn400_whenIncludeMedicationDetailsIsNotBoolean() {
            RestTestResponse response = request()
                    .path("/rx/drugs")
                    .query("demographicNo", 1)
                    .query("includeMedicationDetails", "invalid")
                    .get();

            assertThat(response.getStatus()).isEqualTo(400);
        }

        @Test
        @DisplayName("should include medicationDetails on drugs and favorites endpoints when opted in")
        void shouldIncludeMedicationDetails_whenRequestedOnDrugsAndFavorites() {
            Drug drug = new Drug();
            drug.setId(1);
            drug.setExactMedicationDetails(
                    " 7.50 ",
                    "mL",
                    "250.0 mg/5 mL",
                    "[{\"name\":\"Amoxicillin\",\"strength\":\"250.0\",\"unit\":\"mg/5 mL\"}]");
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), any(String.class))).thenReturn(List.of(drug));
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1),
                    any(io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus.class))).thenReturn(List.of(drug));
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                    .thenAnswer(inv -> List.of(aspirinTransfer()));

            for (String path : List.of("/rx/drugs/all/1", "/rx/drugs/current/1", "/rx/drugs/archived/1")) {
                try (RestTestResponse resp = request().path(path).query("includeMedicationDetails", "true").get()) {
                    assertThat(resp.getStatus()).as(path).isEqualTo(200);
                    var json = responseJson(resp);
                    assertThat(json.at("/drug/0/medicationDetails/quantityText").asText()).as(path).isEqualTo(" 7.50 ");
                    assertThat(json.at("/drug/0/medicationDetails/dispenseUnit").asText()).as(path).isEqualTo("mL");
                }
            }
            try (RestTestResponse resp = request().path("/rx/drugs").query("demographicNo", 1)
                    .query("includeMedicationDetails", "true").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
                assertThat(responseJson(resp).at("/drug/0/medicationDetails/dosageText").asText())
                        .isEqualTo("250.0 mg/5 mL");
            }
            try (RestTestResponse resp = request().path("/rx/drugs").query("demographicNo", 1)
                    .query("includeMedicationDetails", "false").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
                var json = responseJson(resp);
                assertThat(json.at("/drug/0/drugId").intValue()).isEqualTo(1);
                assertThat(json.at("/drug/0/medicationDetails").isMissingNode()).isTrue();
            }

            var favorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
            favorite.setId(10);
            favorite.setQuantity("30");
            favorite.setUnitName("bottle (120 mL)");
            favorite.setDosage("120 mg/5 mL");
            when(mockRxManager.getFavorites("999998")).thenReturn(List.of(favorite));
            when(mockFavoriteConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                    .thenAnswer(inv -> {
                        var ft = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
                        ft.setId(10);
                        return List.of(ft);
                    });
            try (RestTestResponse resp = request().path("/rx/favorites").query("includeMedicationDetails", "true").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
                assertThat(responseJson(resp).at("/drugs/0/medicationDetails/dispenseUnit").asText())
                        .isEqualTo("bottle (120 mL)");
            }
            try (RestTestResponse resp = request().path("/rx/favorites").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
                var json = responseJson(resp);
                assertThat(json.at("/drugs/0/favoriteId").intValue()).isEqualTo(10);
                assertThat(json.at("/drugs/0/medicationDetails").isMissingNode()).isTrue();
            }
        }

        @Test
        void shouldCopyAnOwnedHistoricalFavoriteFromItsGetResponseWithTheMaximumStillUnknown() throws Exception {
            assertHistoricalFavoriteCopy("[{\"name\":\"Synthetic ingredient\"}]", false);
        }

        @Test
        void shouldCopyAnOwnedCompleteIngredientList_whenTheClientEchoesTheDetailedFavorite() throws Exception {
            assertHistoricalFavoriteCopy("[{\"name\":\"Synthetic ingredient\",\"strength\":\"2\",\"unit\":\"mg\"}]", true);
        }

        private void assertHistoricalFavoriteCopy(String components, boolean complete) throws Exception {
            var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FavoriteDao.class);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverterImpl(dao);
            var original = new Favorite();
            original.setId(77);
            original.setProviderNo("999998");
            original.setName("Original");
            original.setBn("Synthetic product");
            original.setTakeMin(2f);
            org.springframework.test.util.ReflectionTestUtils.setField(original, "takeMax", null);
            original.setMedicationComponents(components);
            when(dao.find(Integer.valueOf(77))).thenReturn(original);
            when(mockRxManager.getFavorites("999998")).thenReturn(List.of(original));
            when(mockFavoriteConverter.getAllAsTransferObjects(any(), any())).thenAnswer(inv ->
                    converter.getAllAsTransferObjects(inv.getArgument(0), inv.getArgument(1)));
            when(mockFavoriteConverter.getAsDomainObject(any(), any())).thenAnswer(inv ->
                    converter.getAsDomainObject(inv.getArgument(0), inv.getArgument(1)));
            when(mockRxManager.addFavorite(any())).thenReturn(true);
            for (boolean detailed : new boolean[] {false, true}) {
                var get = request().path("/rx/favorites");
                if (detailed) get.query("includeMedicationDetails", "true");
                com.fasterxml.jackson.databind.node.ObjectNode returned;
                try (RestTestResponse read = get.get()) {
                    assertThat(read.getStatus()).isEqualTo(200);
                    returned = (com.fasterxml.jackson.databind.node.ObjectNode) responseJson(read).at("/drugs/0");
                }
                assertThat(returned.get("takeMin").floatValue()).isEqualTo(2f);
                assertThat(returned.get("takeMax").floatValue()).isZero();
                if (detailed) assertThat(returned.at("/medicationDetails/componentDataComplete").asBoolean()).isEqualTo(complete);
                returned.put("favoriteName", "Renamed copy");
                if (detailed && complete) {
                    var writable = returned.deepCopy();
                    ((com.fasterxml.jackson.databind.node.ObjectNode) writable.get("medicationDetails"))
                            .remove("componentDataComplete");
                    try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(writable))) {
                        assertThat(write.getStatus()).as("copy with output-only metadata omitted").isEqualTo(200);
                    }
                    org.mockito.Mockito.clearInvocations(mockRxManager);
                }
                try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(returned))) {
                    assertThat(write.getStatus()).as("copy from detailed=%s: %s", detailed, write.readEntity(String.class)).isEqualTo(200);
                }
                var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
                org.mockito.Mockito.verify(mockRxManager).addFavorite(saved.capture());
                assertThat(saved.getValue().getName()).isEqualTo("Renamed copy");
                assertThat(saved.getValue().getId()).isNull();
                assertThat(saved.getValue().getTakeMin()).isEqualTo(2f);
                assertThat(saved.getValue().recordedTakeMax()).isNull();
                assertThat(saved.getValue().getMedicationComponents()).isEqualTo(original.getMedicationComponents());
                assertThat(original.getName()).isEqualTo("Original");
                org.mockito.Mockito.clearInvocations(mockRxManager);
                if (detailed) {
                    var changed = returned.deepCopy();
                    ((com.fasterxml.jackson.databind.node.ObjectNode) changed.at("/medicationDetails/components/0"))
                            .put("unit", "mL");
                    try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(changed))) {
                        assertThat(write.getStatus()).isEqualTo(400);
                    }
                    org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).addFavorite(any());
                }
                for (String noName : java.util.Arrays.asList(null, "  ")) {
                    var unnamed = returned.deepCopy();
                    unnamed.put("favoriteName", noName);
                    try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(unnamed))) {
                        assertThat(write.getStatus()).isEqualTo(400);
                    }
                    org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).addFavorite(any());
                }
                for (String refusal : List.of("reversed", "changed product", "different owner", "missing source", "nonpositive source", "unavailable source")) {
                    var bad = returned.deepCopy();
                    if (refusal.equals("reversed")) bad.put("takeMax", 1);
                    if (refusal.equals("changed product")) bad.put("brandName", "Different");
                    if (refusal.equals("different owner")) original.setProviderNo("other");
                    if (refusal.equals("missing source")) bad.remove("favoriteId");
                    if (refusal.equals("nonpositive source")) bad.put("favoriteId", 0);
                    if (refusal.equals("unavailable source")) bad.put("favoriteId", 78);
                    try (RestTestResponse write = request().path("/rx/favorites").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(bad))) {
                        assertThat(write.getStatus()).as(refusal).isEqualTo(400);
                        assertThat(responseJson(write).at("/code").asText()).as(refusal).isEqualTo("INVALID_RX_DOSE_RANGE");
                    } finally {
                        original.setProviderNo("999998");
                    }
                    org.mockito.Mockito.verify(mockRxManager, org.mockito.Mockito.never()).addFavorite(any());
                }
            }
        }

        @Test
        @DisplayName("should enforce _rx read and write privileges on /rx/favorites endpoints")
        void shouldRefuseFavorites_whenRxPrivilegeIsMissing() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
            try (RestTestResponse getResp = request().path("/rx/favorites").get()) {
                assertThat(getResp.getStatus()).isEqualTo(403);
                org.mockito.Mockito.verifyNoInteractions(mockRxManager);
            }
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"),
                    org.mockito.ArgumentMatchers.isNull())).thenReturn(false);
            try (RestTestResponse postResp = request().path("/rx/favorites").post(
                    io.github.carlos_emr.carlos.test.base.RestTestEntity.json(
                            new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1()))) {
                assertThat(postResp.getStatus()).isEqualTo(403);
                org.mockito.Mockito.verifyNoInteractions(mockRxManager);
            }
        }

        @Test
        @DisplayName("should route all drug/favorite endpoints with version/details flags and map OptimisticLockException to 409")
        void shouldRouteDrugFavoriteEndpointsAndMapOptimisticLock_whenRequested() throws Exception {
            Drug drug = new Drug();
            drug.setId(1);
            drug.setDemographicId(1);
            drug.setRowVersion(7L);
            drug.setSpecial("Take 1 daily");
            drug.setExactMedicationDetails("30", "tabs", "500 mg", null);
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1), any(String.class))).thenReturn(List.of(drug));
            when(mockRxManager.getDrugs(any(LoggedInInfo.class), eq(1),
                    any(io.github.carlos_emr.carlos.webserv.rest.to.model.RxStatus.class))).thenReturn(List.of(drug));
            when(mockRxManager.getLongTermDrugs(any(LoggedInInfo.class), eq(1))).thenReturn(List.of(drug));
            when(mockRxManager.addDrug(any(LoggedInInfo.class), any(Drug.class))).thenReturn(drug);
            when(mockRxManager.updateDrug(any(LoggedInInfo.class), any(Drug.class))).thenReturn(drug);
            when(mockRxManager.getDrug(any(LoggedInInfo.class), eq(1))).thenReturn(drug);
            when(mockDrugConverter.getAsDomainObject(any(LoggedInInfo.class), any(DrugTo1.class))).thenReturn(drug);
            when(mockDrugConverter.getAsTransferObject(any(LoggedInInfo.class), any(Drug.class)))
                    .thenAnswer(inv -> aspirinTransfer());
            when(mockDrugConverter.getAllAsTransferObjects(any(LoggedInInfo.class), any()))
                    .thenAnswer(inv -> List.of(aspirinTransfer()));

            try (RestTestResponse resp = request().path("/rx/drugscurrent").query("demographicNo", 1).get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
            }
            try (RestTestResponse resp = request().path("/rx/drugs/ALL/1").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
            }
            try (RestTestResponse resp = request().path("/rx/drugs/longterm/1").get()) {
                assertThat(resp.getStatus()).isEqualTo(200);
            }
            try (RestTestResponse resp = request().path("/rx/new")
                    .query("demographicNo", 1)
                    .query("includeRowVersion", "true")
                    .query("includeMedicationDetails", "true")
                    .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
                assertThat(resp.getStatus()).isEqualTo(200);
                var json = responseJson(resp);
                assertThat(json.at("/drug/rowVersion").asLong()).isEqualTo(7L);
                assertThat(json.at("/drug/medicationDetails/quantityText").asText()).isEqualTo("30");
            }
            try (RestTestResponse resp = request().path("/rx/update")
                    .query("demographicNo", 1)
                    .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(aspirinTransfer()))) {
                assertThat(resp.getStatus()).isEqualTo(200);
                assertThat(responseJson(resp).at("/success")).isEqualTo(com.fasterxml.jackson.databind.node.BooleanNode.TRUE);
            }
            try (RestTestResponse resp = request().path("/rx/drug/1").post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(""))) {
                assertThat(resp.getStatus()).isEqualTo(200);
            }
            when(mockRxManager.prescribe(any(LoggedInInfo.class), any(), eq(1)))
                    .thenThrow(new jakarta.persistence.OptimisticLockException("stale"));
            try (RestTestResponse resp = request().path("/rx/prescribe")
                    .query("demographicNo", 1)
                    .post(io.github.carlos_emr.carlos.test.base.RestTestEntity.json(List.of(aspirinTransfer())))) {
                assertThat(resp.getStatus()).isEqualTo(409);
            }

            var favorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
            when(mockFavoriteConverter.getAsDomainObject(any(LoggedInInfo.class), any())).thenReturn(favorite);
            when(mockRxManager.addFavorite(favorite)).thenReturn(true);
            try (RestTestResponse resp = request().path("/rx/favorites").post(
                    io.github.carlos_emr.carlos.test.base.RestTestEntity.json(
                            new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1()))) {
                assertThat(resp.getStatus()).isEqualTo(200);
                assertThat(responseJson(resp).at("/status").textValue()).isEqualTo("SUCCESS");
            }
        }
    }
}
