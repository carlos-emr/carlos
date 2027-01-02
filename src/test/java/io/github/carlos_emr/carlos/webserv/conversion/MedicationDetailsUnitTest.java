/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.webserv.conversion;

import static org.mockito.Mockito.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.AnnotationIntrospectorPair;
import com.fasterxml.jackson.databind.introspect.JacksonAnnotationIntrospector;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.webserv.rest.util.RestXmlAnnotationIntrospector;
import jakarta.xml.bind.JAXBContext;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;
import io.github.carlos_emr.carlos.webserv.rest.conversion.FavoriteConverterImpl;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
class MedicationDetailsUnitTest {
    @ParameterizedTest
    @CsvSource({"5,1E+999999999999", "1E-999999999999,5"})
    void shouldKeepBothStrengthTextsForReview_whenANumericExponentIsOutsideTheRepresentableRange(
            String productAmount, String ingredientAmount) {
        var details = new MedicationDetails();
        details.setDosageText(productAmount + " mg");
        details.setComponents(List.of(new MedicationDetails.Component("Recorded drug", ingredientAmount, "mg")));
        var read = MedicationDetails.read(null, null, details.getDosageText(), details.encodeComponents());
        assertThat(read.getDosageText()).isEqualTo(productAmount + " mg");
        assertThat(read.getComponents().getFirst().getStrength()).isEqualTo(ingredientAmount);
        assertThat(read.isComponentDataComplete()).isFalse();
        assertThat(read.getRequiresReconciliation()).isTrue();
        assertThatThrownBy(() -> details.validateStrength(null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"'','5','mg'", "'Recorded drug','5',''", "'Recorded drug','5',"})
    void shouldPreserveAnIncompleteHistoricalIngredient_withoutMarkingItComplete(
            String name, String amount, String unit) {
        var details = new MedicationDetails();
        details.setComponents(List.of(new MedicationDetails.Component(name, amount, unit)));
        var read = MedicationDetails.read(null, null, "5 mg", details.encodeComponents());
        assertThat(read.isComponentDataComplete()).isFalse();
        assertThat(read.getComponents().getFirst().getName()).isEqualTo(name);
        assertThat(read.getComponents().getFirst().getUnit()).isEqualTo(unit);
    }

    @Test
    void shouldAcceptTheExactUtf8Limit_whenTheMedicationTextContainsThreeByteCharacters() {
        String exact = "錠".repeat(5_592_405);
        assertThat(MedicationDetails.requireMediumText(exact)).isSameAs(exact);
        assertThatThrownBy(() -> MedicationDetails.requireMediumText(exact + "a"))
                .isInstanceOf(MedicationDetails.FieldCapacityException.class);
    }

    @ParameterizedTest
    @CsvSource({"'mg / 5 mL','mg/5 mL'", "'mg/5 mL','mg  /  5 mL'", "'MIU\t/\t5 mL','MIU/5 mL'",
            "'mg\u00a0/\u00a05 mL','mg/5 mL'", "'mg/5mL','mg / 5.0 mL'"})
    void shouldCompareSingleIngredientConcentrations_withoutChangingTheOriginalUnits(String productUnit, String ingredientUnit) {
        var ingredient = new MedicationDetails.Component("Recorded ingredient", "50.00", ingredientUnit);
        var details = new MedicationDetails();
        details.setDosageText("5 " + productUnit);
        details.setComponents(List.of(ingredient));

        var historical = MedicationDetails.read(null, null, details.getDosageText(), details.encodeComponents());
        assertThat(historical.isComponentDataComplete()).isFalse();
        assertThat(historical.getRequiresReconciliation()).isTrue();
        assertThat(historical.getDosageText()).isEqualTo("5 " + productUnit);
        assertThat(historical.getComponents().getFirst().getUnit()).isEqualTo(ingredientUnit);
        assertThat(historical.getComponents().getFirst().getStrength()).isEqualTo("50.00");
        assertThatThrownBy(() -> details.validateStrength(null, null)).isInstanceOf(IllegalArgumentException.class);

        ingredient.setStrength("5.00");
        details.validateStrength(null, null);
        var matching = MedicationDetails.read(null, null, details.getDosageText(), details.encodeComponents());
        assertThat(matching.isComponentDataComplete()).isTrue();
        assertThat(matching.getComponents().getFirst().getStrength()).isEqualTo("5.00");
        assertThat(matching.getComponents().getFirst().getUnit()).isEqualTo(ingredientUnit);
    }

    @ParameterizedTest
    @CsvSource({"'mIU / 5 mL','MIU/5 mL'", "'mg / 5 mL','mg/10 mL'"})
    void shouldKeepDistinctConcentrationUnits_whenComparingIngredientAmounts(String productUnit, String ingredientUnit) {
        var details = new MedicationDetails();
        details.setDosageText("5 " + productUnit);
        details.setComponents(List.of(new MedicationDetails.Component("Recorded ingredient", "50", ingredientUnit)));
        assertThat(MedicationDetails.read(null, null, details.getDosageText(), details.encodeComponents())
                .isComponentDataComplete()).isTrue();
        details.validateStrength(null, null);
    }

    @ParameterizedTest
    @CsvSource({"json,50", "xml,50", "json,5.00000001", "xml,5.00000001"})
    void shouldRefuseAConflictingSingleIngredientAmount_onADetailedEdit(String format, String amount) throws Exception {
        String json = ",\"components\":[{\"name\":\"Synthetic tablet\",\"strength\":\"" + amount + "\",\"unit\":\"mg\"}]";
        String xml = "<components><component><name>Synthetic tablet</name><strength>" + amount
                + "</strength><unit>mg</unit></component></components>";
        DrugTo1 request = exactIngredientUpdate(format, "5 mg", json, xml);
        request.setForm("Tablet");
        request.setStrength(5f);
        request.setStrengthUnit("mg");
        var converter = new DrugConverterImpl();
        var actor = new LoggedInInfo();
        assertThatThrownBy(() -> converter.getAsDomainObject(actor, request))
                .isInstanceOf(IllegalArgumentException.class);

        var historical = MedicationDetails.read(null, null, "5 mg", request.getMedicationDetails().encodeComponents());
        historical.recordImportContext(null, null, false);
        assertThat(historical.getRequiresReconciliation()).isTrue();
        assertThat(historical.isComponentDataComplete()).isFalse();
        assertThat(historical.getDosageText()).isEqualTo("5 mg");
        assertThat(historical.getComponents().getFirst().getStrength()).isEqualTo(amount);
        request.getMedicationDetails().getComponents().getFirst().setStrength("5.00");
        assertThat(converter.getAsDomainObject(actor, request).getMedicationComponents()).contains("5.00");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "40mg/5ml 200mg/5ml, mg/5ml", "50mcg/act 250mcg/act, mcg/act",
            "600 mg / 50 mg / 300 mg, mg", "5 mg / 160 mg / 12.5 mg, mg",
            "250 mg/5 mL suspension, mg/5 mL", "500 mg / 125 mg tablet, mg",
            "250 mg per 5 mL, mg per 5 mL", "250 mg PER 5 mL, mg PER 5 mL",
            "100 mcg/2 metered doses, mcg/2 metered doses", "100 mcg/metered dose, mcg/metered dose",
            "100 mcg per metered actuation, mcg per metered actuation", "50 mg per 100 g, mg per 100 g",
            "2 g per 100 g, g per 100 g", "10 mg per two unknown measures,",
            "100 mcg/2 unspecified measures,", "100 mcg/2 metered,", "250 mg/5 mL extra words,",
            "5 international units per 2 mL, international units per 2 mL", "1 USP unit/mL, USP unit/mL",
            "250 mg per,", "250 mg / 1/2 mL,", "250 mg per 1e+2 mL, mg per 1e+2 mL"})
    void shouldWithholdAmbiguousStrength_whenRoundTrippingConcentrations(String dosage, String expectedUnit) {
        var source = new io.github.carlos_emr.carlos.commn.model.Favorite();
        source.setProviderNo("999998");
        source.setName("Recorded product");
        source.setDosage(dosage);
        var converter = new FavoriteConverterImpl(mock(FavoriteDao.class));
        var actor = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var dto = converter.getAsTransferObject(actor, source);
        assertThat(dto.getStrengthUnit()).isEqualTo(expectedUnit);
        if (expectedUnit == null) assertThat(dto.getStrength()).isNull();
        else assertThat(dto.getStrength()).isEqualTo(Float.valueOf(dosage.split("[^0-9.]", 2)[0]));
        String legacy = expectedUnit == null ? null : dosage.split("[^0-9.]", 2)[0] + " " + expectedUnit;
        assertThat(converter.getAsDomainObject(actor, dto).getDosage()).isEqualTo(legacy);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0xd800, 0xdc00})
    void shouldRejectUnpairedSurrogatesInQuantityAndDispensingUnit(int invalid) {
        var details = new MedicationDetails();
        String malformed = String.valueOf((char) invalid);
        details.setQuantityText(malformed);
        assertThatThrownBy(() -> details.validateQuantity(null)).isInstanceOf(IllegalArgumentException.class);
        details.setQuantityText("1");
        details.setDispenseUnit(malformed);
        assertThatThrownBy(() -> details.validateQuantity(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldOmitMedicationDetails_forLegacyResponses() throws Exception {
        ObjectMapper mapper = restMapper();
        JAXBContext xml = JAXBContext.newInstance(DrugTo1.class, FavoriteTo1.class);
        for (Object legacy : List.of(new DrugTo1(), new FavoriteTo1())) {
            assertThat(mapper.writeValueAsString(legacy)).doesNotContain("medicationDetails");
            StringWriter body = new StringWriter();
            xml.createMarshaller().marshal(legacy, body);
            assertThat(body.toString()).doesNotContain("medicationDetails");
        }
    }

    @Test
    void shouldPreserveRecordedComponents_inJsonAndXml() throws Exception {
        var entered = new MedicationDetails();
        entered.setQuantityText(" 7.50 ");
        entered.setDispenseUnit("mL");
        entered.setDosageText("250.0 mg/5 mL + 31.25 mg/5 mL");
        entered.setComponents(List.of(new MedicationDetails.Component("Ingredient A", "250.0", "mg/5 mL"),
                new MedicationDetails.Component("Ingredient B", "31.25", "mg/5 mL")));
        var stored = MedicationDetails.read(entered.getQuantityText(), entered.getDispenseUnit(),
                entered.getDosageText(), entered.encodeComponents());
        assertThat(stored.isComponentDataComplete()).isTrue();
        DrugTo1 dto = new DrugTo1();
        dto.setMedicationDetails(stored);
        ObjectMapper mapper = restMapper();
        String json = mapper.writeValueAsString(dto);
        var details = mapper.readTree(json).path("medicationDetails");
        assertThat(details.path("components").isArray()).isTrue();
        assertThat(details.has("component")).isFalse();
        assertComplete(mapper.readValue(json, DrugTo1.class).getMedicationDetails());
        JAXBContext xml = JAXBContext.newInstance(DrugTo1.class);
        StringWriter body = new StringWriter();
        xml.createMarshaller().marshal(dto, body);
        assertComplete(((DrugTo1) xml.createUnmarshaller().unmarshal(new StringReader(body.toString()))).getMedicationDetails());
        assertThatThrownBy(() -> stored.validateQuantity(7)).isInstanceOf(IllegalArgumentException.class);
        assertThat(MedicationDetails.read("1/2 bottle", null, "250 mg", null).isComponentDataComplete()).isFalse();
    }

    @Test
    void shouldConvertFavoriteWithExactDetailsAndLegacyStrength_viaFavoriteConverter() {
        var converter = new FavoriteConverterImpl(mock(FavoriteDao.class));
        var loggedInInfo = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);

        var optIn = new FavoriteTo1();
        optIn.setFavoriteName("Opt-in Suspension");
        optIn.setBrandName("Synthetic Suspension");
        optIn.setGenericName("Synthetic Suspension");
        optIn.setTakeMin(1f);
        optIn.setTakeMax(1f);
        optIn.setPrn(false);
        var details = new MedicationDetails();
        details.setQuantityText("7.5");
        details.setDispenseUnit("mL");
        details.setDosageText("250 mg/5 mL");
        details.setComponents(List.of(new MedicationDetails.Component("Ingredient A", "250", "mg/5 mL")));
        optIn.setMedicationDetails(details);

        var convertedOptIn = converter.getAsDomainObject(loggedInInfo, optIn);
        assertThat(convertedOptIn.isExactMedicationDetails()).isTrue();
        assertThat(convertedOptIn.getQuantity()).isEqualTo("7.5");
        assertThat(convertedOptIn.getUnitName()).isEqualTo("mL");
        assertThat(convertedOptIn.getDosage()).isEqualTo("250 mg/5 mL");
        assertThat(convertedOptIn.getUnit()).isEqualTo("mg/5 mL");
        var prescriptionDto = new DrugTo1();
        prescriptionDto.setDemographicNo(1);
        prescriptionDto.setArchived(false);
        prescriptionDto.setPrn(false);
        prescriptionDto.setMedicationDetails(details);
        var prescription = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl()
                .getAsDomainObject(loggedInInfo, prescriptionDto);
        assertThat(prescription.getUnit()).isEqualTo("mg/5 mL");
        assertThat(prescription.getUnitName()).isEqualTo("mL");
        assertThat(convertedOptIn.getMedicationComponents()).contains("Ingredient A");

        var clearedComponents = new FavoriteTo1();
        clearedComponents.setFavoriteName("Cleared Components");
        clearedComponents.setTakeMin(1f);
        clearedComponents.setTakeMax(1f);
        clearedComponents.setPrn(false);
        var emptyDetails = new MedicationDetails();
        emptyDetails.setQuantityText("30");
        emptyDetails.setDosageText("500 mg");
        clearedComponents.setMedicationDetails(emptyDetails);

        var convertedCleared = converter.getAsDomainObject(loggedInInfo, clearedComponents);
        assertThat(convertedCleared.isExactMedicationDetails()).isTrue();
        assertThat(convertedCleared.getMedicationComponents()).isNull();

        var legacy = new FavoriteTo1();
        legacy.setFavoriteName("Legacy Tablet");
        legacy.setTakeMin(1f);
        legacy.setTakeMax(1f);
        legacy.setPrn(false);
        legacy.setQuantity(30);
        legacy.setStrength(500f);
        legacy.setStrengthUnit("mg");
        legacy.setRepeats(2);

        var convertedLegacy = converter.getAsDomainObject(loggedInInfo, legacy);
        assertThat(convertedLegacy.isExactMedicationDetails()).isFalse();
        assertThat(convertedLegacy.getDosage()).isEqualTo("500 mg");
        assertThat(convertedLegacy.getUnit()).isEqualTo("mg");
        assertThat(convertedLegacy.getQuantity()).isEqualTo("30");
        assertThat(convertedLegacy.getRepeat()).isEqualTo(2);

        convertedOptIn.setId(42);
        convertedOptIn.setDuration("10");
        convertedOptIn.setNosubs(true);
        var back = converter.getAsTransferObject(loggedInInfo, convertedOptIn);
        assertThat(back.getDuration()).isEqualTo(10);
        assertThat(back.getQuantity()).isNull();
        assertThat(back.getStrength()).isEqualTo(250f);
        assertThat(back.getStrengthUnit()).isEqualTo("mg/5 mL");
        assertThat(back.getNoSubstitutions()).isTrue();

        var legacyNoSubs = new FavoriteTo1();
        legacyNoSubs.setFavoriteName("Legacy NoSubs");
        legacyNoSubs.setTakeMin(1f);
        legacyNoSubs.setTakeMax(1f);
        legacyNoSubs.setPrn(false);
        legacyNoSubs.setNoSubstitutions(true);
        legacyNoSubs.setStrength(500f);
        legacyNoSubs.setStrengthUnit("mg");
        var convertedNoSubs = converter.getAsDomainObject(loggedInInfo, legacyNoSubs);
        assertThat(convertedNoSubs.isNosubs()).isTrue();
        assertThat(convertedNoSubs.getDosage()).isEqualTo("500 mg");

        var omittedPrnAndName = new FavoriteTo1();
        omittedPrnAndName.setProviderNo(12345);
        omittedPrnAndName.setTakeMin(1f);
        omittedPrnAndName.setTakeMax(1f);
        assertThatThrownBy(() -> converter.getAsDomainObject(loggedInInfo, omittedPrnAndName))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("favorite name");
        omittedPrnAndName.setFavoriteName("  ");
        assertThatThrownBy(() -> converter.getAsDomainObject(loggedInInfo, omittedPrnAndName))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("favorite name");
        omittedPrnAndName.setFavoriteName("Recorded favorite");
        var convertedSparse = converter.getAsDomainObject(loggedInInfo, omittedPrnAndName);
        assertThat(convertedSparse.getProviderNo()).isEqualTo("999998");
        assertThat(convertedSparse.getName()).isEqualTo("Recorded favorite");
        assertThat(convertedSparse.isPrn()).isFalse();
        assertThat(convertedSparse.isNosubs()).isFalse();

        var originalDrug = new io.github.carlos_emr.carlos.commn.model.Drug();
        originalDrug.setGenericName("Amoxicillin");
        originalDrug.setBrandName("Amoxil");
        originalDrug.setDrugForm("TAB");
        originalDrug.setDosage("500 mg");
        originalDrug.setUnit("mg");
        var updatedSameDosage = new io.github.carlos_emr.carlos.commn.model.Drug();
        updatedSameDosage.setGenericName("Amoxicillin");
        updatedSameDosage.setBrandName("Amoxil");
        updatedSameDosage.setDrugForm("TAB");
        updatedSameDosage.setExactMedicationDetails("7.5", "mL", "500 mg", null);
        updatedSameDosage.preserveUnchangedMedicationValues(originalDrug);
        assertThat(updatedSameDosage.getUnit()).isEqualTo("mg");

        // Clearing dosageText must NOT carry a product strength unit ("mg") forward as an administered dose unit.
        var clearedDosage = new io.github.carlos_emr.carlos.commn.model.Drug();
        clearedDosage.setGenericName("Amoxicillin");
        clearedDosage.setBrandName("Amoxil");
        clearedDosage.setDrugForm("TAB");
        clearedDosage.setExactMedicationDetails("30", "tabs", null, null);
        clearedDosage.preserveUnchangedMedicationValues(originalDrug);
        assertThat(clearedDosage.getDosage()).isNull();
        assertThat(clearedDosage.getUnit()).isNull();
        assertThat(io.github.carlos_emr.carlos.prescript.util.RxUtil.recordedDoseUnit(
                clearedDosage.getUnit(), clearedDosage.getDrugForm(), clearedDosage.getDosage(), clearedDosage.getCdsDoseText()))
                .isNull();

        // Changing dosageText derives the new strength unit instead of keeping the stale one.
        var changedDosage = new io.github.carlos_emr.carlos.commn.model.Drug();
        changedDosage.setGenericName("Amoxicillin");
        changedDosage.setBrandName("Amoxil");
        changedDosage.setDrugForm("TAB");
        changedDosage.setExactMedicationDetails("30", "tabs", "250 mcg", null);
        changedDosage.preserveUnchangedMedicationValues(originalDrug);
        assertThat(changedDosage.getUnit()).isEqualTo("mcg");

        // Explicit unit on changed dosageText is retained as supplied.
        var explicitUnitChangedDosage = new io.github.carlos_emr.carlos.commn.model.Drug();
        explicitUnitChangedDosage.setGenericName("Amoxicillin");
        explicitUnitChangedDosage.setBrandName("Amoxil");
        explicitUnitChangedDosage.setDrugForm("TAB");
        explicitUnitChangedDosage.setUnit("TAB");
        explicitUnitChangedDosage.setExactMedicationDetails("30", "tabs", "250 mcg", null);
        explicitUnitChangedDosage.preserveUnchangedMedicationValues(originalDrug);
        assertThat(explicitUnitChangedDosage.getUnit()).isEqualTo("TAB");

        // A verified administered dose unit ("TAB" matching drugForm) is preserved across dosageText clearing.
        var verifiedUnitOriginal = new io.github.carlos_emr.carlos.commn.model.Drug();
        verifiedUnitOriginal.setGenericName("Amoxicillin");
        verifiedUnitOriginal.setBrandName("Amoxil");
        verifiedUnitOriginal.setDrugForm("TAB");
        verifiedUnitOriginal.setDosage("500 mg");
        verifiedUnitOriginal.setUnit("TAB");
        var clearedWithVerifiedUnit = new io.github.carlos_emr.carlos.commn.model.Drug();
        clearedWithVerifiedUnit.setGenericName("Amoxicillin");
        clearedWithVerifiedUnit.setBrandName("Amoxil");
        clearedWithVerifiedUnit.setDrugForm("TAB");
        clearedWithVerifiedUnit.setExactMedicationDetails("30", "tabs", null, null);
        clearedWithVerifiedUnit.preserveUnchangedMedicationValues(verifiedUnitOriginal);
        assertThat(clearedWithVerifiedUnit.getUnit()).isEqualTo("TAB");
    }

    @Test
    void shouldKeepTheOriginalArchiveTimestamp_whenTheExposedDateIsMutated() throws Exception {
        var activeWithPriorDate = new io.github.carlos_emr.carlos.commn.model.Drug();
        java.util.Date initialDate = new java.util.Date(1_700_000_000_000L);
        activeWithPriorDate.setArchivedDate(initialDate);
        activeWithPriorDate.archive();
        activeWithPriorDate.getArchivedDate().setTime(1_800_000_000_000L);
        var snapshotField = io.github.carlos_emr.carlos.commn.model.Drug.class.getDeclaredField("archivedDateBeforeLifecycle");
        snapshotField.setAccessible(true);
        assertThat(snapshotField.get(activeWithPriorDate)).isEqualTo(new java.util.Date(1_700_000_000_000L));

    }

    @Test
    void shouldPreserveNullAndOverriddenMedicationFields_whenSavingLoadedPrescriptions() throws Exception {
        var drugDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        var originalBeans = new java.util.HashMap<Class<?>, Object>();
        try (var springUtils = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            originalBeans.put(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(org.mockito.ArgumentMatchers.any(Class.class)))
                    .thenAnswer(inv -> originalBeans.get(inv.getArgument(0)));

            var exactSource = new io.github.carlos_emr.carlos.commn.model.Drug();
            try {
                var idField = io.github.carlos_emr.carlos.commn.model.Drug.class.getDeclaredField("id");
                idField.setAccessible(true);
                idField.set(exactSource, 91);
                for (String nullableField : List.of("takeMin", "takeMax", "repeat", "customInstructions",
                        "shortTerm", "customNote", "hideFromCpp", "startDateUnknown", "dispenseInternal")) {
                    var field = io.github.carlos_emr.carlos.commn.model.Drug.class.getDeclaredField(nullableField);
                    field.setAccessible(true);
                    field.set(exactSource, null);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            exactSource.setProviderNo("999998");
            exactSource.setDemographicId(1001);
            exactSource.setBrandName("Synthetic Suspension");
            exactSource.setSpecial("Take as directed");
            exactSource.setExactMedicationDetails(null, "  mL  ", " 250 mg ", "[{\"name\":\"Amoxicillin\",\"strength\":\"250\",\"unit\":\"mg\"}]");
            org.mockito.Mockito.when(drugDao.find(91)).thenReturn(exactSource);
            org.mockito.Mockito.when(drugDao.getMaxPosition(1001)).thenReturn(1);
            var persistedHolder = new java.util.concurrent.atomic.AtomicReference<io.github.carlos_emr.carlos.commn.model.Drug>();
            org.mockito.Mockito.doAnswer(inv -> {
                io.github.carlos_emr.carlos.commn.model.Drug persisted = inv.getArgument(0);
                persisted.setId(92);
                persistedHolder.set(persisted);
                return null;
            }).when(drugDao).persist(org.mockito.ArgumentMatchers.any(io.github.carlos_emr.carlos.commn.model.Drug.class));

            var rxData = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData();
            var loadedRx = rxData.getPrescriptionIfPresent(91);
            loadedRx.setLongTerm(true);
            loadedRx.setShortTerm(false);
            assertThat(loadedRx.Save(loadedRx.getScript_no())).isTrue();

            var replacement = persistedHolder.get();
            assertThat(replacement.getLongTerm()).isTrue();
            assertThat(replacement.getQuantity()).isNull();
            assertThat(replacement.getUnitName()).isEqualTo("  mL  ");
            assertThat(replacement.getDosage()).isEqualTo(" 250 mg ");
            assertThat(replacement.getMedicationComponents()).contains("Amoxicillin");
            for (String nullableField : List.of("takeMin", "takeMax", "repeat", "customInstructions",
                    "shortTerm", "customNote", "hideFromCpp", "startDateUnknown", "dispenseInternal")) {
                var field = io.github.carlos_emr.carlos.commn.model.Drug.class.getDeclaredField(nullableField);
                field.setAccessible(true);
                assertThat(field.get(replacement)).as(nullableField).isNull();
            }

            // Explicit non-default values on loaded drugs (including hideFromCpp=true) must also survive Save().
            var explicitSource = new io.github.carlos_emr.carlos.commn.model.Drug();
            explicitSource.setId(95);
            explicitSource.setProviderNo("999998");
            explicitSource.setDemographicId(1001);
            explicitSource.setBrandName("Synthetic Hidden");
            explicitSource.setSpecial("Take 1 tab daily");
            explicitSource.setTakeMin(1f);
            explicitSource.setTakeMax(2f);
            explicitSource.setRepeat(3);
            explicitSource.setCustomInstructions(true);
            explicitSource.setShortTerm(true);
            explicitSource.setCustomNote(true);
            explicitSource.setHideFromCpp(true);
            explicitSource.setStartDateUnknown(true);
            explicitSource.setDispenseInternal(true);
            org.mockito.Mockito.when(drugDao.find(95)).thenReturn(explicitSource);
            var loadedExplicit = rxData.getPrescriptionIfPresent(95);
            loadedExplicit.setLongTerm(true);
            assertThat(loadedExplicit.Save(loadedExplicit.getScript_no())).isTrue();
            var explicitReplacement = persistedHolder.get();
            assertThat(explicitReplacement.getHideFromCpp()).isTrue();
            assertThat(explicitReplacement.getTakeMin()).isEqualTo(1f);
            assertThat(explicitReplacement.getTakeMax()).isEqualTo(2f);
            assertThat(explicitReplacement.getRepeat()).isEqualTo(3);
            assertThat(explicitReplacement.isCustomInstructions()).isTrue();
            assertThat(explicitReplacement.getShortTerm()).isTrue();
            assertThat(explicitReplacement.isCustomNote()).isTrue();
            assertThat(explicitReplacement.getStartDateUnknown()).isTrue();
            assertThat(explicitReplacement.getDispenseInternal()).isTrue();

            // Non-default overrides on a row that previously had SQL NULL columns must not revert to NULL.
            var modifiedFromNulls = new io.github.carlos_emr.carlos.commn.model.Drug();
            modifiedFromNulls.setTakeMin(1f);
            modifiedFromNulls.setTakeMax(1f);
            modifiedFromNulls.setRepeat(1);
            modifiedFromNulls.setCustomInstructions(true);
            modifiedFromNulls.setShortTerm(true);
            modifiedFromNulls.setCustomNote(true);
            modifiedFromNulls.setHideFromCpp(true);
            modifiedFromNulls.setStartDateUnknown(true);
            modifiedFromNulls.setDispenseInternal(true);
            modifiedFromNulls.restoreNullDefaultColumns(exactSource.nullDefaultColumnsMask());
            assertThat(modifiedFromNulls.getTakeMin()).isEqualTo(1f);
            assertThat(modifiedFromNulls.getTakeMax()).isEqualTo(1f);
            assertThat(modifiedFromNulls.getRepeat()).isEqualTo(1);
            assertThat(modifiedFromNulls.isCustomInstructions()).isTrue();
            assertThat(modifiedFromNulls.getShortTerm()).isTrue();
            assertThat(modifiedFromNulls.isCustomNote()).isTrue();
            assertThat(modifiedFromNulls.getHideFromCpp()).isTrue();
            assertThat(modifiedFromNulls.getStartDateUnknown()).isTrue();
            assertThat(modifiedFromNulls.getDispenseInternal()).isTrue();

        }
    }

    @Test
    void shouldUseFreshRecordedComponents_whenRenamingOrSavingAFavouriteFromAPrescription() {
        var favoriteDao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.FavoriteDao.class);
        try (var springUtils = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.commn.dao.FavoriteDao.class)).thenReturn(favoriteDao);
            var exactSource = new io.github.carlos_emr.carlos.commn.model.Drug();
            exactSource.setBrandName("Synthetic Suspension");
            exactSource.setExactMedicationDetails(null, "mL", "250 mg", "[{\"name\":\"Amoxicillin\"}]");
            var staleRow = new io.github.carlos_emr.carlos.commn.model.Favorite();
            staleRow.setId(42);
            staleRow.setProviderNo("999998");
            staleRow.setName("Old Name");
            staleRow.setMedicationComponents("[{\"name\":\"Old\",\"strength\":\"10\",\"unit\":\"mg\"}]");
            var freshRow = new io.github.carlos_emr.carlos.commn.model.Favorite();
            freshRow.setId(42);
            freshRow.setProviderNo("999998");
            freshRow.setName("Old Name");
            freshRow.setMedicationComponents("[{\"name\":\"Updated\",\"strength\":\"20\",\"unit\":\"mg\"}]");

            org.mockito.Mockito.when(favoriteDao.find(42)).thenReturn(staleRow, freshRow);
            var favDto = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData().getFavorite(42);
            favDto.setFavoriteName("Renamed Favorite");
            assertThat(favDto.Save()).isTrue();
            assertThat(freshRow.getName()).isEqualTo("Renamed Favorite");
            assertThat(freshRow.getMedicationComponents()).contains("Updated");

            org.mockito.Mockito.when(favoriteDao.createOrFind(org.mockito.ArgumentMatchers.any()))
                    .thenAnswer(inv -> {
                        io.github.carlos_emr.carlos.commn.model.Favorite created = inv.getArgument(0);
                        created.setId(43);
                        return created;
                    });
            assertThat(io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.addToFavorites("999998", "From Rx", exactSource)).isTrue();
            org.mockito.Mockito.verify(favoriteDao).createOrFind(org.mockito.ArgumentMatchers.argThat(
                    created -> created.getMedicationComponents() != null && created.getMedicationComponents().contains("Amoxicillin")));
        }

    }

    @Test
    void shouldRetainTheAdministeredUnit_whenAProductStrengthChanges() throws Exception {
        // Preserve verified administered Drug.unit across same-product strength updates on both opt-in and legacy paths.
        var originalWithAdminUnit = new io.github.carlos_emr.carlos.commn.model.Drug();
        originalWithAdminUnit.setRegionalIdentifier("02240123");
        originalWithAdminUnit.setBrandName("Synthetic Synth");
        originalWithAdminUnit.setGenericName("levothyroxine");
        originalWithAdminUnit.setDrugForm("TAB");
        originalWithAdminUnit.setUnit("TAB");
        originalWithAdminUnit.setDosage("500 mg");

        var optInUpdate = new io.github.carlos_emr.carlos.commn.model.Drug();
        optInUpdate.setRegionalIdentifier("02240123");
        optInUpdate.setBrandName("Synthetic Synth");
        optInUpdate.setGenericName("levothyroxine");
        optInUpdate.setDrugForm("TAB");
        optInUpdate.setUnit("mcg");
        optInUpdate.setExactMedicationDetails("30", "tablets", "250 mcg", null);
        optInUpdate.preserveUnchangedMedicationValues(originalWithAdminUnit);
        assertThat(optInUpdate.getUnit()).isEqualTo("TAB");
        assertThat(optInUpdate.getDosage()).isEqualTo("250 mcg");

        var legacyStrengthUpdate = new io.github.carlos_emr.carlos.commn.model.Drug();
        legacyStrengthUpdate.setRegionalIdentifier("02240123");
        legacyStrengthUpdate.setBrandName("Synthetic Synth");
        legacyStrengthUpdate.setGenericName("levothyroxine");
        legacyStrengthUpdate.setDrugForm("TAB");
        legacyStrengthUpdate.setUnit("mcg");
        legacyStrengthUpdate.setDosage("250 mcg");
        legacyStrengthUpdate.preserveUnchangedMedicationValues(originalWithAdminUnit);
        assertThat(legacyStrengthUpdate.getUnit()).isEqualTo("TAB");
        assertThat(legacyStrengthUpdate.getDosage()).isEqualTo("250 mcg");

    }

    private static io.github.carlos_emr.carlos.commn.model.Drug originalMedication() {
        var baseOriginal = new io.github.carlos_emr.carlos.commn.model.Drug();
        baseOriginal.setRegionalIdentifier("02240123");
        baseOriginal.setBrandName("BrandX");
        baseOriginal.setGenericName("genx");
        baseOriginal.setCustomName("CustomX");
        baseOriginal.setDrugForm("TAB");
        baseOriginal.setSpecial("  Take 1  ");
        baseOriginal.setSpecialInstruction("  With food  ");
        baseOriginal.setRoute("PO");
        baseOriginal.setMethod("Take");
        baseOriginal.setFreqCode("OD");
        baseOriginal.setExactMedicationDetails("30.5", "tablets", "100 mg", null);
        baseOriginal.setUnit("mg");

        return baseOriginal;
    }

    @Test
    void shouldMatchEachProductIdentifier_beforeRestoringRecordedQuantity() {
        var baseOriginal = originalMedication();
        // The matching control inherits the exact source quantity. Each individual mismatch must prevent it.
        for (int mismatch = -1; mismatch < 5; mismatch++) {
            var other = new io.github.carlos_emr.carlos.commn.model.Drug();
            other.setRegionalIdentifier(mismatch == 0 ? "99999999" : "02240123");
            other.setBrandName(mismatch == 1 ? "OtherBrand" : "BrandX");
            other.setGenericName(mismatch == 2 ? "othergen" : "genx");
            other.setCustomName(mismatch == 3 ? "OtherCustom" : "CustomX");
            other.setDrugForm(mismatch == 4 ? "CAP" : "TAB");
            other.preserveUnchangedMedicationValues(baseOriginal);
            assertThat(other.getQuantity()).as("changed identity field %s", mismatch)
                    .isEqualTo(mismatch == -1 ? "30.5" : null);
        }

    }

    @Test
    void shouldKeepEditedClinicalFields() throws Exception {
        var baseOriginal = originalMedication();
        // Changed special/specialInstruction/route/method/freqCode/quantity/unitName/dosage are retained.
        var changedFields = new io.github.carlos_emr.carlos.commn.model.Drug();
        changedFields.setRegionalIdentifier("02240123");
        changedFields.setBrandName("BrandX");
        changedFields.setGenericName("genx");
        changedFields.setCustomName("CustomX");
        changedFields.setDrugForm("TAB");
        changedFields.setSpecial("Take 2");
        changedFields.setSpecialInstruction("At bedtime");
        changedFields.setRoute("SL");
        changedFields.setMethod("Dissolve");
        changedFields.setFreqCode("BID");
        changedFields.setQuantity("60");
        changedFields.setUnitName("caps");
        changedFields.setDosage("200 mg");
        changedFields.preserveUnchangedMedicationValues(baseOriginal);
        assertThat(changedFields.getSpecial()).isEqualTo("Take 2");
        assertThat(changedFields.getSpecialInstruction()).isEqualTo("At bedtime");
        assertThat(changedFields.getRoute()).isEqualTo("SL");
        assertThat(changedFields.getMethod()).isEqualTo("Dissolve");
        assertThat(changedFields.getFreqCode()).isEqualTo("BID");
        assertThat(changedFields.getQuantity()).isEqualTo("60");
        assertThat(changedFields.getUnitName()).isEqualTo("caps");
        assertThat(changedFields.getDosage()).isEqualTo("200 mg");

    }

    @Test
    void shouldRestoreOriginalTextForUnchangedClinicalFields() throws Exception {
        var baseOriginal = originalMedication();
        // Unchanged trimmed special/specialInstruction/route/method/freqCode and null quantity/dosage restore originals.
        var unchangedTrimmed = new io.github.carlos_emr.carlos.commn.model.Drug();
        unchangedTrimmed.setRegionalIdentifier("02240123");
        unchangedTrimmed.setBrandName("BrandX");
        unchangedTrimmed.setGenericName("genx");
        unchangedTrimmed.setCustomName("CustomX");
        unchangedTrimmed.setDrugForm("TAB");
        unchangedTrimmed.setSpecial("Take 1");
        unchangedTrimmed.setSpecialInstruction("With food");
        unchangedTrimmed.setRoute("PO");
        unchangedTrimmed.setMethod("Take");
        unchangedTrimmed.setFreqCode("OD");
        unchangedTrimmed.preserveUnchangedMedicationValues(baseOriginal);
        assertThat(unchangedTrimmed.getQuantity()).isEqualTo("30.5");
        assertThat(unchangedTrimmed.getUnitName()).isEqualTo("tablets");
        assertThat(unchangedTrimmed.getDosage()).isEqualTo("100 mg");

    }

    @Test
    void shouldRestoreAnExactQuantityAndStrength_whenALegacyClientEchoesRoundedValues() throws Exception {
        // Legacy client echoing rounded whole quantity ("30") and projected dosage ("100 mg") preserves original spellings.
        var wholeOriginal = new io.github.carlos_emr.carlos.commn.model.Drug();
        wholeOriginal.setRegionalIdentifier("02240123");
        wholeOriginal.setBrandName("BrandX");
        wholeOriginal.setGenericName("genx");
        wholeOriginal.setCustomName("CustomX");
        wholeOriginal.setDrugForm("TAB");
        wholeOriginal.setExactMedicationDetails("30.0", "tablets", "100.0 mg", null);
        wholeOriginal.setUnit("mg");
        var echoedLegacy = new io.github.carlos_emr.carlos.commn.model.Drug();
        echoedLegacy.setRegionalIdentifier("02240123");
        echoedLegacy.setBrandName("BrandX");
        echoedLegacy.setGenericName("genx");
        echoedLegacy.setCustomName("CustomX");
        echoedLegacy.setDrugForm("TAB");
        echoedLegacy.setQuantity("30");
        echoedLegacy.setDosage("100 mg");
        echoedLegacy.preserveUnchangedMedicationValues(wholeOriginal);
        assertThat(echoedLegacy.getQuantity()).isEqualTo("30.0");
        assertThat(echoedLegacy.getDosage()).isEqualTo("100.0 mg");

    }

    @Test
    void shouldDeriveTheNewStrengthUnit_whenAnExactUpdateOmitsIt() throws Exception {
        var baseOriginal = originalMedication();
        // Opt-in exact update with new strength and null unit derives unit from new dosage.
        var optInNewStrength = new io.github.carlos_emr.carlos.commn.model.Drug();
        optInNewStrength.setRegionalIdentifier("02240123");
        optInNewStrength.setBrandName("BrandX");
        optInNewStrength.setGenericName("genx");
        optInNewStrength.setCustomName("CustomX");
        optInNewStrength.setDrugForm("TAB");
        optInNewStrength.setExactMedicationDetails("30", "tablets", "250 mcg", null);
        optInNewStrength.preserveUnchangedMedicationValues(baseOriginal);
        assertThat(optInNewStrength.getUnit()).isEqualTo("mcg");

    }

    @Test
    void shouldCaptureTheOriginalLifecycleOnlyOnce_whenArchivingRepeatedly() throws Exception {
        // An archive captures the original lifecycle state once, including when its timestamp changes.
        var rxModel = new io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription(0, "999998", 1);
        rxModel.setMedicationComponents("[{\"name\":\"X\",\"strength\":\"10\",\"unit\":\"mg\"}]");
        var copied = new io.github.carlos_emr.carlos.commn.model.Drug(rxModel);
        assertThat(copied.getMedicationComponents()).contains("\"X\"");
        assertThat(copied.isHideFromDrugProfile()).isFalse();
        copied.setHideFromDrugProfile(true);
        assertThat(copied.isHideFromDrugProfile()).isTrue();
        var archDate = new java.util.Date(1704067200000L);
        copied.archive("allergy", archDate);
        copied.archive("allergy", archDate);
        assertThat(copied.isArchived()).isTrue();
        assertThat(copied.getArchivedDate()).isEqualTo(archDate);
        assertThat(copied).extracting("archivedBeforeLifecycle", "archivedDateBeforeLifecycle", "archivedReasonBeforeLifecycle")
                .containsExactly(false, null, null);
        var later = new java.util.Date(1704153600000L);
        copied.archive("allergy", later);
        assertThat(copied.getArchivedDate()).isEqualTo(later);
        copied.archive("other", later);
        assertThat(copied.isArchived()).isTrue();
        assertThat(copied.getArchivedReason()).isEqualTo("other");
        assertThat(copied).extracting("archivedBeforeLifecycle", "archivedDateBeforeLifecycle", "archivedReasonBeforeLifecycle")
                .containsExactly(false, null, null);
    }

    @Test
    void shouldPreserveSingleIngredientTopicalConcentration_andAvoidLossyLegacyProjection() {
        for (String components : new String[] {null, "[{\"name\":\"lidocaine\"}]"}) {
            var strength = MedicationDetails.legacyStrength("2 mg/100 mg", components, "cream", "lidocaine");
            assertThat(strength.amount()).isEqualTo(2f);
            assertThat(strength.unit()).isEqualTo("mg/100 mg");
            var details = MedicationDetails.read(null, null, "2 mg/100 mg", components);
            details.validateStrength(2f, "mg/100 mg", details.projectedDrugStrength("cream", "lidocaine"));
        }
        // Cover MedicationDetails.componentCount across null, blank, empty, JSON null, invalid JSON, and populated arrays.
        assertThat(MedicationDetails.componentCount(null)).isNull();
        assertThat(MedicationDetails.componentCount("   ")).isNull();
        assertThat(MedicationDetails.componentCount("[]")).isNull();
        assertThat(MedicationDetails.componentCount("null")).isNull();
        assertThat(MedicationDetails.componentCount("{invalid-json")).isNull();
        String oneComponentJson = "[{\"name\":\"Hydrocortisone\",\"strength\":\"1\",\"unit\":\"g/100 g\"}]";
        String twoComponentJson = "[{\"name\":\"Ampicillin\",\"strength\":\"2\",\"unit\":\"g\"},{\"name\":\"Sulbactam\",\"strength\":\"1\",\"unit\":\"g\"}]";
        assertThat(MedicationDetails.componentCount(oneComponentJson)).isEqualTo(1);
        assertThat(MedicationDetails.componentCount(twoComponentJson)).isEqualTo(2);

        var loggedInInfo = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);

        // Single-ingredient topical favorite ("1 g/100 g") preserves its concentration basis through legacy FavoriteTo1 round-trip.
        var favoriteDao = mock(FavoriteDao.class);
        var favoriteConverter = new FavoriteConverterImpl(favoriteDao);
        var singleTopicalFavorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
        singleTopicalFavorite.setId(51);
        org.mockito.Mockito.when(favoriteDao.find(singleTopicalFavorite.getId())).thenReturn(singleTopicalFavorite);
        singleTopicalFavorite.setProviderNo("999998");
        singleTopicalFavorite.setName("Topical Cream 1%");
        singleTopicalFavorite.setDosage("1 g/100 g");
        singleTopicalFavorite.setMedicationComponents(oneComponentJson);
        var topicalDto = favoriteConverter.getAsTransferObject(loggedInInfo, singleTopicalFavorite);
        assertThat(topicalDto.getStrength()).isEqualTo(1.0f);
        assertThat(topicalDto.getStrengthUnit()).isEqualTo("g/100 g");
        var roundTrippedFavorite = favoriteConverter.getAsDomainObject(loggedInInfo, topicalDto);
        assertThat(roundTrippedFavorite.getDosage()).isEqualTo("1 g/100 g");

        // Legacy favorite without component metadata avoids emitting misleading standalone "1.0 g".
        var legacyTopicalFavorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
        legacyTopicalFavorite.setId(52);
        legacyTopicalFavorite.setProviderNo("999998");
        legacyTopicalFavorite.setName("Legacy Topical Cream");
        legacyTopicalFavorite.setDosage("1 g/100 g");
        var legacyTopicalDto = favoriteConverter.getAsTransferObject(loggedInInfo, legacyTopicalFavorite);
        assertThat(legacyTopicalDto.getStrength()).isNull();
        assertThat(legacyTopicalDto.getStrengthUnit()).isNull();

        var combination = new MedicationDetails();
        combination.setDosageText("1 g/100 g + 2 g/100 g");
        combination.setComponents(List.of(new MedicationDetails.Component("A", "1", "g/100 g"),
                new MedicationDetails.Component("B", "2", "g/100 g")));
        singleTopicalFavorite.setDosage(combination.getDosageText());
        singleTopicalFavorite.setMedicationComponents(combination.encodeComponents());
        var combinationDto = favoriteConverter.getAsTransferObject(loggedInInfo, singleTopicalFavorite);
        assertThat(combinationDto.getStrengthUnit()).isEqualTo("g/100 g");
        combination.validateStrength(combinationDto.getStrength(), combinationDto.getStrengthUnit());
        var combinationCopy = favoriteConverter.getAsDomainObject(loggedInInfo, combinationDto);
        assertThat(combinationCopy.getDosage()).isEqualTo(combination.getDosageText());
        assertThat(combinationCopy.getMedicationComponents()).isEqualTo(combination.encodeComponents());
        assertThat(favoriteConverter.getAsTransferObject(loggedInInfo, combinationCopy).getStrength())
                .isEqualTo(combinationDto.getStrength());

        singleTopicalFavorite.setMedicationComponents(null);
        singleTopicalFavorite.setDosage("10 mg/2 tablets");
        var counted = favoriteConverter.getAsTransferObject(loggedInInfo, singleTopicalFavorite);
        assertThat(counted.getStrengthUnit()).isEqualTo("mg/2 tablets");
        assertThat(favoriteConverter.getAsDomainObject(loggedInInfo, counted).getDosage()).isEqualTo("10 mg/2 tablets");

        // Opt-in validateStrength accepts echoed "1.0 g/100 g" for single-ingredient topical and rejects lossy "1.0 g".
        var topicalDetails = new MedicationDetails();
        topicalDetails.setDosageText("1 g/100 g");
        topicalDetails.setComponents(List.of(new MedicationDetails.Component("Hydrocortisone", "1", "g/100 g")));
        topicalDetails.validateStrength(1.0f, "g/100 g");
        assertThatThrownBy(() -> topicalDetails.validateStrength(1.0f, "g"))
                .isInstanceOf(IllegalArgumentException.class);

        // DrugConverterImpl and Drug.preserveUnchangedMedicationValues preserve single-ingredient "1 g/100 g" and protect legacy text.
        var drugConverter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var singleTopicalDrug = new io.github.carlos_emr.carlos.commn.model.Drug();
        singleTopicalDrug.setId(61);
        singleTopicalDrug.setDemographicId(1);
        singleTopicalDrug.setProviderNo("999998");
        singleTopicalDrug.setBrandName("Hydrocortisone Cream");
        singleTopicalDrug.setDrugForm("CREAM");
        singleTopicalDrug.setDosage("1.0 g/100 g");
        singleTopicalDrug.setUnit("g/100 g");
        singleTopicalDrug.setMedicationComponents(oneComponentJson);
        var drugDto = drugConverter.getAsTransferObject(loggedInInfo, singleTopicalDrug);
        assertThat(drugDto.getStrength()).isEqualTo(1.0f);
        assertThat(drugDto.getStrengthUnit()).isEqualTo("g/100 g");

        var echoedDrug = new io.github.carlos_emr.carlos.commn.model.Drug();
        echoedDrug.setBrandName("Hydrocortisone Cream");
        echoedDrug.setDrugForm("CREAM");
        echoedDrug.setDosage("1 g/100 g");
        echoedDrug.preserveUnchangedMedicationValues(singleTopicalDrug);
        assertThat(echoedDrug.getDosage()).isEqualTo("1.0 g/100 g");
        assertThat(echoedDrug.getUnit()).isEqualTo("g/100 g");
        assertThat(echoedDrug.getMedicationComponents()).isEqualTo(oneComponentJson);

        var legacyTopicalDrug = new io.github.carlos_emr.carlos.commn.model.Drug();
        legacyTopicalDrug.setId(62);
        legacyTopicalDrug.setDemographicId(1);
        legacyTopicalDrug.setProviderNo("999998");
        legacyTopicalDrug.setBrandName("Legacy Cream");
        legacyTopicalDrug.setDosage("1 g/100 g");
        var legacyDrugDto = drugConverter.getAsTransferObject(loggedInInfo, legacyTopicalDrug);
        assertThat(legacyDrugDto.getStrength()).isNull();
        assertThat(legacyDrugDto.getStrengthUnit()).isEqualTo("1 g/100 g");
        assertThat(drugConverter.getAsDomainObject(loggedInInfo, legacyDrugDto).getDosage()).isEqualTo("1 g/100 g");
    }

    private static ObjectMapper restMapper() {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.setAnnotationIntrospector(new AnnotationIntrospectorPair(new JacksonAnnotationIntrospector(),
                new RestXmlAnnotationIntrospector(mapper.getTypeFactory())));
    }

    private static void assertComplete(MedicationDetails details) {
        assertThat(details.getQuantityText()).isEqualTo(" 7.50 ");
        assertThat(details.getDispenseUnit()).isEqualTo("mL");
        assertThat(details.getDosageText()).isEqualTo("250.0 mg/5 mL + 31.25 mg/5 mL");
        assertThat(details.getComponents()).extracting(MedicationDetails.Component::getName)
                .containsExactly("Ingredient A", "Ingredient B");
        assertThat(details.getComponents()).extracting(MedicationDetails.Component::getStrength)
                .containsExactly("250.0", "31.25");
        assertThat(details.getComponents()).extracting(MedicationDetails.Component::getUnit)
                .containsOnly("mg/5 mL");
    }

    @Test
    void shouldPreserveLongStrength_whenExactFieldsMeetStorageLimits() {
        var actor = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        actor.setLoggedInProvider(provider);
        String freeText = "Compounded Hydrocortisone 1% / Clotrimazole 1% in Glaxal Base";
        var details = new MedicationDetails();
        details.setDosageText(freeText);
        details.setQuantityText("量".repeat(1024));
        details.setDispenseUnit("💊".repeat(50));
        var drug = new io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1();
        drug.setArchived(false);
        drug.setPrn(false);
        drug.setMedicationDetails(details);
        var favorite = new io.github.carlos_emr.carlos.webserv.rest.to.model.FavoriteTo1();
        favorite.setFavoriteName("Recorded product");
        favorite.setMedicationDetails(details);
        var drugs = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var favorites = new FavoriteConverterImpl(mock(FavoriteDao.class));
        assertThat(drugs.getAsDomainObject(actor, drug).getDosage()).isEqualTo(freeText);
        assertThat(drugs.getAsDomainObject(actor, drug).getUnit()).isNull();
        var stored = favorites.getAsDomainObject(actor, favorite);
        assertThat(stored.getDosage()).isEqualTo(freeText);
        assertThat(stored.getUnit()).isNull();
        assertThat(stored.getSpecial()).isEmpty();
        details.setDispenseUnit("💊".repeat(51));
        assertThatThrownBy(() -> drugs.getAsDomainObject(actor, drug)).isInstanceOf(MedicationDetails.FieldCapacityException.class);
        details.setDispenseUnit("g");
        details.setQuantityText("7".repeat(1025));
        assertThatThrownBy(() -> favorites.getAsDomainObject(actor, favorite)).isInstanceOf(MedicationDetails.FieldCapacityException.class);
    }

    @Test
    void shouldRetainAnUnknownNativeMaximumOnALegacyJsonOrXmlEcho_andAllowADetailedZero() throws Exception {
        var source = new io.github.carlos_emr.carlos.commn.model.Drug();
        source.setId(88);
        source.setDemographicId(42);
        source.setProviderNo("456");
        source.setCustomName("Written medication");
        source.setTakeMin(2f);
        source.restoreNullDefaultColumns(2);
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var transfer = converter.getAsTransferObject(null, source);
        var mapper = restMapper();
        var binding = jakarta.xml.bind.JAXBContext.newInstance(DrugTo1.class);
        var output = new java.io.StringWriter();
        binding.createMarshaller().marshal(transfer, output);
        for (var dto : List.of(mapper.readValue(mapper.writeValueAsBytes(transfer), DrugTo1.class),
                (DrugTo1) binding.createUnmarshaller().unmarshal(new java.io.StringReader(output.toString())))) {
            assertThat(dto.hasSubmittedTakeMax()).isTrue();
            assertThat(dto.getTakeMax()).isZero();
            dto.setAdditionalInstructions("Keep the original dose");
            var replacement = converter.getAsDomainObject(prescriber(), dto);
            replacement.prepareForReplacement(source);
            assertThat(replacement.getTakeMin()).isEqualTo(2f);
            assertThat(replacement.nullDefaultColumnsMask() & 2).isEqualTo(2);
            dto.setMedicationDetails(MedicationDetails.read(null, null, null, null));
            var detailed = converter.getAsDomainObject(prescriber(), dto);
            detailed.prepareForReplacement(source);
            assertThat(detailed.getTakeMax()).isZero();
            assertThat(detailed.nullDefaultColumnsMask() & 2).isZero();
        }
        assertThat(source.nullDefaultColumnsMask() & 2).isEqualTo(2);
    }

    @Test
    void shouldDistinguishOmittedAndExplicitZeros_inJsonAndXmlBindings() throws Exception {
        var mapper = restMapper();
        var type = io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1.class;
        var adapter = jakarta.xml.bind.JAXBContext.newInstance(type).createUnmarshaller();
        var fields = List.of("takeMin", "takeMax", "repeats");
        for (int mask = 0; mask < 8; mask++) {
            var jsonFields = mapper.createObjectNode();
            var xmlFields = new StringBuilder("<drug>");
            for (int i = 0; i < fields.size(); i++) {
                if ((mask & (1 << i)) == 0) continue;
                String field = fields.get(i);
                jsonFields.put(field, 0);
                xmlFields.append('<').append(field).append(">0</").append(field).append('>');
            }
            xmlFields.append("</drug>");
            var json = mapper.treeToValue(jsonFields, type);
            var xml = adapter.unmarshal(new javax.xml.transform.stream.StreamSource(
                    new java.io.StringReader(xmlFields.toString())), type).getValue();
            for (var dto : List.of(json, xml)) {
                assertThat(dto.hasSubmittedTakeMin()).isEqualTo((mask & 1) != 0);
                assertThat(dto.hasSubmittedTakeMax()).isEqualTo((mask & 2) != 0);
                assertThat(dto.hasSubmittedRepeats()).isEqualTo((mask & 4) != 0);
                var source = new io.github.carlos_emr.carlos.commn.model.Drug();
                source.restoreNullDefaultColumns(7);
                for (boolean exactDetails : List.of(false, true)) {
                    var replacement = new io.github.carlos_emr.carlos.commn.model.Drug();
                    replacement.recordRestFieldPresence(false, dto.hasSubmittedTakeMin(), dto.hasSubmittedTakeMax(), dto.hasSubmittedRepeats());
                    replacement.setRepeat(dto.getRepeats());
                    replacement.setTakeMin(dto.getTakeMin());
                    replacement.setTakeMax(dto.getTakeMax());
                    if (exactDetails) replacement.setExactMedicationDetails(null, null, null, null);
                    replacement.preserveUnchangedMedicationValues(source);
                    int expectedNulls = exactDetails ? 7 ^ mask : 7 ^ (mask & 4);
                    assertThat(replacement.nullDefaultColumnsMask() & 7).as("exact details=%s, submitted=%s", exactDetails, mask)
                            .isEqualTo(expectedNulls);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "missing", value = {"missing,missing", "A12,missing", "0012,12", "1234567,missing"})
    void shouldRetainTheExactFavouriteOwner_whenAnOlderClientRequiresANumericProvider(
            String source, Integer numeric) throws Exception {
        var favorite = new io.github.carlos_emr.carlos.commn.model.Favorite();
        favorite.setProviderNo(source);
        var converted = new FavoriteConverterImpl(mock(FavoriteDao.class))
                .getAsTransferObject(null, favorite);
        assertThat(converted.getProviderIdentifier()).isEqualTo(source);
        assertThat(converted.getProviderNo()).isEqualTo(numeric);
    }

    @Test
    void shouldKeepIncompleteIngredientsReadable_whenStrengthOrUnitIsMissing() {
        String stored = "[{\"name\":\"Synthetic ingredient\",\"unit\":\"mg\"}]";
        assertThat(MedicationDetails.hasReadableComponents(stored)).isTrue();
        var partial = MedicationDetails.read("1", null, "5 mg", stored);
        assertThat(partial.isComponentDataComplete()).isFalse();
        assertThat(partial.getComponents().getFirst().getStrength()).isNull();
        assertThat(MedicationDetails.legacyStrength("5 mg", stored).unit()).isEqualTo("mg");
        assertThat(MedicationDetails.read("1", null, null, "[{\"name\":\"Synthetic\",\"strength\":\"1\"}]")
                .isComponentDataComplete()).isFalse();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"as labelled", "0", "-2"})
    void shouldRetainAnIngredientButMarkItIncomplete_whenItsStrengthIsNotAPositiveNumber(String strength) {
        String stored = "[{\"name\":\"Synthetic ingredient\",\"strength\":\"" + strength + "\",\"unit\":\"mg\"}]";
        var details = MedicationDetails.read("4", "tablet", "5 mg", stored);

        assertThat(details.isComponentDataComplete()).isFalse();
        assertThat(details.isComponentDataInvalid()).isFalse();
        assertThat(details.getComponents().getFirst().getStrength()).isEqualTo(strength);
        assertThat(details.projectedStrengthUnit()).isEqualTo("mg");
    }

    @Test
    void shouldRejectAnEmptyIngredientAndOversizeDosage_beforeSerializingAReplacement() {
        var details = new MedicationDetails();
        details.setComponents(List.of(new MedicationDetails.Component()));
        assertThatThrownBy(details::encodeComponents).isInstanceOf(IllegalArgumentException.class);
        details.setDosageText("é".repeat(8_388_608));
        assertThatThrownBy(() -> details.validateQuantity(null)).isInstanceOf(MedicationDetails.FieldCapacityException.class);
    }

    private static LoggedInInfo prescriber() {
        var user = new LoggedInInfo();
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("999998");
        user.setLoggedInProvider(provider);
        return user;
    }

    @ParameterizedTest
    @CsvSource({"'<strengthUnit/>',true", "'<strengthUnit>   </strengthUnit>',true",
            "'<strengthUnit>mg</strengthUnit>',false"})
    void shouldRecognizeAnAbsentXmlStrengthUnit_whenExactDosageIsUnitless(String unit, boolean accepted)
            throws Exception {
        String xml = "<drug><providerNo>999998</providerNo><demographicNo>1</demographicNo><archived>false</archived><prn>false</prn>" + unit
                + "<medicationDetails><dosageText>5</dosageText></medicationDetails></drug>";
        var request = JAXBContext.newInstance(DrugTo1.class).createUnmarshaller().unmarshal(
                new javax.xml.transform.stream.StreamSource(new java.io.StringReader(xml)), DrugTo1.class).getValue();
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        if (accepted) {
            assertThat(converter.getAsDomainObject(prescriber(), request).getDosage()).isEqualTo("5");
        } else {
            assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), request)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "missing", value = {"1 g/100 g,missing,1,g/100 g,1",
            "500 mg/1 g,CREAM,500,mg,2"})
    void shouldUseOriginalIngredientEvidence_forAnEchoedStrengthWithOmittedComponents(
            String dosage, String form, float amount, String unit, int count) {
        var original = new Drug();
        original.setId(5);
        original.setProviderNo("12345");
        original.setDrugForm(form);
        original.setGenericName("Synthetic product");
        var ingredients = new MedicationDetails();
        var first = new MedicationDetails.Component("First", Float.toString(amount), unit);
        ingredients.setComponents(count == 1 ? List.of(first) : List.of(first, new MedicationDetails.Component("Second", "1", "g")));
        original.setExactMedicationDetails(null, null, dosage, ingredients.encodeComponents());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var wire = converter.getAsTransferObject(null, original);
        assertThat(wire.getStrength()).isEqualTo(amount);
        assertThat(wire.getStrengthUnit()).isEqualTo(unit);
        var omitted = new MedicationDetails();
        omitted.setDosageText(dosage);
        wire.setMedicationDetails(omitted);
        var edit = converter.getAsDomainObject(prescriber(), wire);
        edit.prepareForReplacement(original);
        assertThat(edit.getMedicationComponents()).isEqualTo(original.getMedicationComponents());

        wire.setStrength(amount + 1);
        assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), wire).prepareForReplacement(original))
                .isInstanceOf(IllegalArgumentException.class);
        wire.setStrength(amount);
        wire.setGenericName("Replacement product");
        assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), wire).prepareForReplacement(original))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), wire).validateRestStrengthEcho())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectConflictingIngredientStrengthEvenWhenTheReplacementOmitsComponents() {
        var original = new Drug();
        original.setId(5);
        original.setProviderNo("12345");
        original.setGenericName("Synthetic product");
        var details = new MedicationDetails();
        details.setComponents(List.of(new MedicationDetails.Component("Ingredient", "10", "mg")));
        original.setExactMedicationDetails("30", "tablet", "5 mg", details.encodeComponents());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var wire = converter.getAsTransferObject(null, original);
        wire.setStrength(null);
        wire.setStrengthUnit(null);
        wire.setQuantity(60);
        details.setQuantityText("60");
        details.setDispenseUnit("tablet");
        details.setDosageText("5 mg");
        wire.setMedicationDetails(details);

        assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), wire))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ingredient and product strengths disagree");
        var omitted = new MedicationDetails();
        omitted.setQuantityText("60");
        omitted.setDispenseUnit("tablet");
        omitted.setDosageText("5 mg");
        wire.setMedicationDetails(omitted);

        assertThatThrownBy(() -> converter.getAsDomainObject(prescriber(), wire).prepareForReplacement(original))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ingredient and product strengths disagree");
        assertThat(original.getQuantity()).isEqualTo("30");
        assertThat(original.isArchived()).isFalse();
    }

    @Test
    void shouldReportTheStorageLimit_whenIngredientsExceedTheEncodedByteCapacity() {
        var details = new MedicationDetails();
        details.setComponents(List.of(new MedicationDetails.Component("💊".repeat(4_194_304), null, null)));
        assertThatThrownBy(details::encodeComponents).isInstanceOf(MedicationDetails.FieldCapacityException.class);
        details.setComponents(List.of());
        assertThat(details.encodeComponents()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"json,unchanged", "xml,unchanged", "json,newDosage", "xml,newDosage",
            "json,newProduct", "xml,newProduct"})
    void shouldRetainOmittedReadableIngredientsOnlyForTheSameProductAndDosage_onAnExactRestUpdate(
            String format, String edit) throws Exception {
        var details = new MedicationDetails();
        details.setComponents(List.of(new MedicationDetails.Component("Recorded ingredient", "5", "mg")));
        String original = "  " + details.encodeComponents() + " ";
        var source = new Drug();
        source.setCustomName("Recorded product");
        source.setExactMedicationDetails(null, null, "5 mg", original);
        String dosage = "newDosage".equals(edit) ? "10 mg" : "5 mg";
        DrugTo1 request = exactIngredientUpdate(format, dosage, "", "");
        request.setCustomName("newProduct".equals(edit) ? "Another product" : "Recorded product");
        request.setAdditionalInstructions("Changed pharmacy note");
        var replacement = new DrugConverterImpl().getAsDomainObject(new LoggedInInfo(), request);
        replacement.preserveUnchangedMedicationValues(source);

        assertThat(replacement.getMedicationComponents()).isEqualTo("unchanged".equals(edit) ? original : null);
        assertThat(replacement.getSpecialInstruction()).isEqualTo("Changed pharmacy note");
        assertThat(source.getMedicationComponents()).isEqualTo(original);
    }

    @ParameterizedTest
    @CsvSource({"json,null", "json,empty", "xml,nil", "xml,empty"})
    void shouldHonorAnExplicitClearOfReadableIngredients_onASameProductUpdate(String format, String shape)
            throws Exception {
        var original = new MedicationDetails();
        original.setComponents(List.of(new MedicationDetails.Component("Recorded ingredient", "5", "mg")));
        var source = new Drug();
        source.setExactMedicationDetails(null, null, "5 mg", original.encodeComponents());
        String jsonList = "empty".equals(shape) ? "[]" : "null";
        String xmlList = "empty".equals(shape) ? "<components/>"
                : "<components xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:nil=\"true\"/>";
        DrugTo1 request = exactIngredientUpdate(format, "5 mg", ",\"components\":" + jsonList, xmlList);
        var replacement = new DrugConverterImpl().getAsDomainObject(new LoggedInInfo(), request);
        replacement.preserveUnchangedMedicationValues(source);

        assertThat(replacement.getMedicationComponents()).isNull();
        assertThat(source.getMedicationComponents()).isEqualTo(original.encodeComponents());
    }

    private static DrugTo1 exactIngredientUpdate(String format, String dosage, String jsonMember, String xmlMember)
            throws Exception {
        DrugTo1 request;
        if ("json".equals(format)) {
            String json = "{\"medicationDetails\":{\"dosageText\":\"" + dosage + "\"" + jsonMember + "}}";
            request = restMapper().readValue(json, DrugTo1.class);
        } else {
            String xml = "<drugTo1><medicationDetails><dosageText>" + dosage + "</dosageText>" + xmlMember
                    + "</medicationDetails></drugTo1>";
            request = JAXBContext.newInstance(DrugTo1.class).createUnmarshaller()
                    .unmarshal(new javax.xml.transform.stream.StreamSource(new StringReader(xml)), DrugTo1.class).getValue();
        }
        request.setArchived(false);
        request.setPrn(false);
        return request;
    }

    @Test
    void shouldDistinguishAnExplicitIngredientClear_whenUpdatingAnUnreadableList() throws Exception {
        var source = new io.github.carlos_emr.carlos.commn.model.Drug();
        source.setExactMedicationDetails(null, null, "5 mg", "{");
        var actor = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        for (String member : List.of("", ",\"components\":null", ",\"components\":[]")) {
            var transfer = restMapper().readValue("{\"medicationDetails\":{\"dosageText\":\"5 mg\"" + member + "}}", DrugTo1.class);
            transfer.setArchived(false);
            transfer.setPrn(false);
            var candidate = converter.getAsDomainObject(actor, transfer);
            candidate.preserveUnchangedMedicationValues(source);
            assertThat(candidate.getMedicationComponents()).as(member).isEqualTo(member.isEmpty() ? "{" : null);
        }
        var xml = JAXBContext.newInstance(DrugTo1.class);
        for (String member : List.of("", "<components/>", "<components xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:nil=\"true\"/>")) {
            String text = "<drugTo1><medicationDetails><dosageText>5 mg</dosageText>" + member + "</medicationDetails></drugTo1>";
            var transfer = xml.createUnmarshaller().unmarshal(new javax.xml.transform.stream.StreamSource(new StringReader(text)), DrugTo1.class).getValue();
            transfer.setArchived(false);
            transfer.setPrn(false);
            var candidate = converter.getAsDomainObject(actor, transfer);
            candidate.preserveUnchangedMedicationValues(source);
            assertThat(candidate.getMedicationComponents()).as(member).isEqualTo(member.isEmpty() ? "{" : null);
        }
        var details = MedicationDetails.read(null, null, "5 mg", "{");
        assertThat(restMapper().writeValueAsString(details)).contains("componentDataInvalid").doesNotContain("\"components\"");
        var dto = new DrugTo1();
        dto.setMedicationDetails(MedicationDetails.read(null, null, null, null));
        StringWriter ordinary = new StringWriter();
        xml.createMarshaller().marshal(dto, ordinary);
        assertThat(ordinary.toString()).doesNotContain("componentDataInvalid");
        dto.setMedicationDetails(details);
        StringWriter flagged = new StringWriter();
        xml.createMarshaller().marshal(dto, flagged);
        assertThat(flagged.toString()).contains("<componentDataInvalid>true</componentDataInvalid>");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "{", "null", "{}", "[null]", "[{}]", "[] trailing"})
    void shouldFlagMalformedHistoricalIngredients_whenEditingUnrelatedFields(String historical) {
        var details = MedicationDetails.read("2", "packs", "5 mg", historical);
        assertThat(details.isComponentDataInvalid()).isTrue();
        assertThat(details.isComponentDataComplete()).isFalse();
        assertThat(details.getQuantityText()).isEqualTo("2");
        var original = new io.github.carlos_emr.carlos.commn.model.Drug();
        original.setExactMedicationDetails("2", "packs", "5 mg", historical);
        var echo = new io.github.carlos_emr.carlos.commn.model.Drug();
        echo.setExactMedicationDetails("2", "packs", "5 mg", null);
        echo.preserveUnchangedMedicationValues(original);
        assertThat(echo.getMedicationComponents()).isEqualTo(historical);
        echo.setExactMedicationDetails("2", "packs", "5 mg", "[]");
        echo.preserveUnchangedMedicationValues(original);
        assertThat(echo.getMedicationComponents()).isEqualTo("[]");
    }

}
