/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Migrated from legacy JUnit 4 DrugConverterTest to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.webserv.conversion;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.DrugLookUpManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DrugTo1;

/**
 * Unit tests for {@link DrugConverterImpl}.
 *
 * <p>Tests domain-to-transfer and transfer-to-domain conversion of Drug objects,
 * including drug strength population logic.
 * Migrated from legacy JUnit 4 DrugConverterTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DrugConverter unit tests")
class DrugConverterUnitTest {

    private TestableDrugConverter converter;
    private LoggedInInfo info;

    @BeforeEach
    void setUp() {
        converter = new TestableDrugConverter();
        converter.setDrugLookUpManager(new MockDrugLookUpManager());
        info = new LoggedInInfo();
    }

    @Nested
    @DisplayName("Domain to Transfer conversion")
    class DomainToTransfer {

        @Test
        @DisplayName("should convert all Drug fields to DrugTo1 transfer object")
        void shouldConvertAllDrugFields_toDrugTo1() {
            Date startDate = new Date();
            Date endDate = new Date();
            Date archivedDate = new Date();

            Drug d = new Drug();
            d.setId(1);
            d.setRowVersion(19L);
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

            DrugTo1 t = converter.getAsTransferObject(info, d);

            assertThat(t.getDrugId()).isEqualTo(1);
            assertThat(t.getRowVersion()).isNull(); // The REST endpoint owns the response opt-in.
            assertThat(t.getDemographicNo()).isEqualTo(1);
            assertThat(t.getProviderNo()).isEqualTo("1");
            assertThat(t.getBrandName()).isEqualTo("Foobar");
            assertThat(t.getGenericName()).isEqualTo("Barbang");
            assertThat(t.getRegionalIdentifier()).isEqualTo("12345");
            assertThat(t.getAtc()).isEqualTo("abcde");
            assertThat(t.getTakeMin()).isCloseTo(1.0f, org.assertj.core.data.Offset.offset(0.01f));
            assertThat(t.getTakeMax()).isCloseTo(2.0f, org.assertj.core.data.Offset.offset(0.01f));
            assertThat(t.getRxDate().toString()).isEqualTo(startDate.toString());
            assertThat(t.getEndDate().toString()).isEqualTo(endDate.toString());
            assertThat(t.getFrequency()).isEqualTo("BID");
            assertThat(t.getDuration()).isEqualTo(28);
            assertThat(t.getDurationUnit()).isEqualTo("D");
            assertThat(t.getRoute()).isEqualTo("PO");
            assertThat(t.getForm()).isEqualTo("TAB");
            assertThat(t.isPrn()).isTrue();
            assertThat(t.getMethod()).isEqualTo("Take");
            assertThat(t.getRepeats()).isEqualTo(5);
            assertThat(t.getInstructions()).isEqualTo("some string");
            assertThat(t.getArchivedDate().toString()).isEqualTo(archivedDate.toString());
            assertThat(t.getArchivedReason()).isEqualTo("reason");
            assertThat(t.isArchived()).isFalse();
        }
    }

    @Nested
    @DisplayName("Transfer to Domain conversion")
    class TransferToDomain {

        @Test
        @DisplayName("should convert all DrugTo1 fields to Drug domain object")
        void shouldConvertAllDrugTo1Fields_toDrugDomain() {
            Date startDate = new Date();
            Date endDate = new Date();
            Date archivedDate = new Date();

            DrugTo1 t = new DrugTo1();
            t.setRowVersion(7L);
            t.setDemographicNo(1);
            t.setProviderNo("1");
            t.setGenericName("bangbar");
            t.setBrandName("foobar");
            t.setRegionalIdentifier("12345");
            t.setAtc("abcde");
            t.setTakeMax(2.0f);
            t.setTakeMin(1.0f);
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
            t.setStrength(10.0f);
            t.setStrengthUnit("MG");
            t.setExternalProvider("foo");
            t.setLongTerm(false);
            t.setNoSubstitutions(false);

            Drug d = converter.getAsDomainObject(info, t);

            assertThat(d.getRowVersion()).isEqualTo(7L);
            assertThat(d.getDemographicId()).isEqualTo(1);
            assertThat(d.getProviderNo()).isEqualTo("1");
            assertThat(d.getGenericName()).isEqualTo("bangbar");
            assertThat(d.getBrandName()).isEqualTo("foobar");
            assertThat(d.getRegionalIdentifier()).isEqualTo("12345");
            assertThat(d.getAtc()).isEqualTo("abcde");
            assertThat(d.getTakeMin()).isCloseTo(1.0f, org.assertj.core.data.Offset.offset(0.01f));
            assertThat(d.getTakeMax()).isCloseTo(2.0f, org.assertj.core.data.Offset.offset(0.01f));
            assertThat(d.getRxDate().toString()).isEqualTo(startDate.toString());
            assertThat(d.getEndDate().toString()).isEqualTo(endDate.toString());
            assertThat(d.getFreqCode()).isEqualTo("BID");
            assertThat(d.getDuration()).isEqualTo("28");
            assertThat(d.getDurUnit()).isEqualTo("D");
            assertThat(d.getRoute()).isEqualTo("PO");
            assertThat(d.getDrugForm()).isEqualTo("TAB");
            assertThat(d.getMethod()).isEqualTo("take");
            assertThat(d.getSpecial()).isEqualTo("some string");
            assertThat(d.isPrn()).isFalse();
            assertThat(d.getArchivedReason()).isEqualTo("reason");
            assertThat(d.isArchived()).isFalse();
            assertThat(d.getArchivedDate().toString()).isEqualTo(archivedDate.toString());
            assertThat(d.isLongTerm()).isFalse();
            assertThat(d.isNoSubs()).isFalse();
            assertThat(d.getOutsideProviderName()).isEqualTo("foo");
        }
    }

    @Nested
    @DisplayName("Drug strength population")
    class DrugStrength {

        @Test
        @DisplayName("should populate drug strength with normal input")
        void shouldPopulateDrugStrength_withNormalInput() {
            Drug d = new Drug();
            DrugTo1 t = new DrugTo1();
            t.setStrengthUnit("mg");
            t.setStrength(100f);

            Boolean result = converter.populateDrugStrength(d, t);

            assertThat(d.getDosage()).isEqualTo("100.0 mg");
            assertThat(d.getUnit()).isEqualTo("mg");
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should default drug strength when no strength info provided")
        void shouldDefaultDrugStrength_whenNoStrengthInfo() {
            Drug d = new Drug();
            d.setBrandName("aspirin");
            DrugTo1 t = new DrugTo1();

            Boolean result = converter.populateDrugStrength(d, t);

            assertThat(d.getDosage()).isEqualTo("1.0 mg");
            assertThat(d.getUnit()).isEqualTo("mg");
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when strength is null")
        void shouldReturnFalse_whenStrengthIsNull() {
            Drug d = new Drug();
            DrugTo1 t = new DrugTo1();
            t.setStrengthUnit("mg");
            t.setStrength(null);

            assertThat(converter.populateDrugStrength(d, t)).isFalse();
        }

        @Test
        @DisplayName("should return false when strength unit is null")
        void shouldReturnFalse_whenStrengthUnitIsNull() {
            Drug d = new Drug();
            DrugTo1 t = new DrugTo1();
            t.setStrengthUnit(null);
            t.setStrength(100f);

            assertThat(converter.populateDrugStrength(d, t)).isFalse();
        }
    }

    @Nested
    @DisplayName("To1 strength population from drug lookup")
    class To1Strength {

        @Test
        @DisplayName("should populate To1 strength from drug lookup for recognized drug")
        void shouldPopulateTo1Strength_forRecognizedDrug() {
            DrugTo1 t = new DrugTo1();
            Drug d = new Drug();
            d.setBrandName("aspirin");

            Boolean resp = converter.populateTo1Strength(t, d);

            assertThat(resp).isTrue();
            assertThat(t.getStrength()).isEqualTo(1.0f);
            assertThat(t.getStrengthUnit()).isEqualTo("mg");
        }

        @Test
        @DisplayName("should not overwrite existing strength")
        void shouldNotOverwriteStrength_whenAlreadySet() {
            DrugTo1 t = new DrugTo1();
            t.setStrength(100.0f);
            Drug d = new Drug();
            d.setBrandName("aspirin");

            assertThat(converter.populateTo1Strength(t, d)).isFalse();
            assertThat(t.getStrength()).isEqualTo(100.0f);
        }

        @Test
        @DisplayName("should not overwrite existing strength unit")
        void shouldNotOverwriteStrengthUnit_whenAlreadySet() {
            DrugTo1 t = new DrugTo1();
            t.setStrengthUnit("mg");
            Drug d = new Drug();
            d.setBrandName("aspirin");

            assertThat(converter.populateTo1Strength(t, d)).isFalse();
            assertThat(t.getStrengthUnit()).isEqualTo("mg");
        }

        @Test
        @DisplayName("should return false for null brand name")
        void shouldReturnFalse_forNullBrandName() {
            DrugTo1 t = new DrugTo1();
            Drug d = new Drug();

            assertThat(converter.populateTo1Strength(t, d)).isFalse();
        }

        @Test
        @DisplayName("should return false for unrecognized drug")
        void shouldReturnFalse_forUnrecognizedDrug() {
            DrugTo1 t = new DrugTo1();
            Drug d = new Drug();
            d.setBrandName("not aspirin");

            assertThat(converter.populateTo1Strength(t, d)).isFalse();
        }

        @Test
        @DisplayName("should sanitize null dosage and invalid duration values without leaking untrusted text")
        void shouldSanitizeNullDosageAndInvalidDuration_whenConverting() {
            Drug nullDosageDrug = new Drug();
            nullDosageDrug.setId(99);
            nullDosageDrug.setDemographicId(1);
            nullDosageDrug.setDosage(null);

            try (LogCapture capture = LogCapture.forLogger(DrugConverterImpl.class)) {
                DrugTo1 converted = converter.getAsTransferObject(info, nullDosageDrug);
                assertThat(converted.getStrength()).isNull();
                assertThat(converted.getDuration()).isNull();
                assertThat(capture.messages()).isEmpty();
            }

            Drug paddedDurationDrug = new Drug();
            paddedDurationDrug.setId(98);
            paddedDurationDrug.setDemographicId(1);
            paddedDurationDrug.setDuration(" 28 ");
            paddedDurationDrug.setDosage("250 mg");
            DrugTo1 fromPaddedDuration = converter.getAsTransferObject(info, paddedDurationDrug);
            assertThat(fromPaddedDuration.getDuration()).isEqualTo(28);
            assertThat(fromPaddedDuration.getStrength()).isEqualTo(250.0f);
            assertThat(fromPaddedDuration.getStrengthUnit()).isEqualTo("mg");

            Drug blankDurationDrug = new Drug();
            blankDurationDrug.setId(97);
            blankDurationDrug.setDemographicId(1);
            blankDurationDrug.setDuration("   ");
            Drug invalidDurationDrug = new Drug();
            invalidDurationDrug.setId(96);
            invalidDurationDrug.setDemographicId(1);
            invalidDurationDrug.setDuration("secret-duration-text");
            try (LogCapture capture = LogCapture.forLogger(DrugConverterImpl.class)) {
                assertThat(converter.getAsTransferObject(info, blankDurationDrug).getDuration()).isNull();
                assertThat(converter.getAsTransferObject(info, invalidDurationDrug).getDuration()).isNull();
                assertThat(capture.messages())
                    .containsExactly("Duration value was not parseable as integer")
                    .allSatisfy(msg -> assertThat(msg).doesNotContain("secret-duration-text"));
            }

            DrugTo1 nullDurationTo1 = new DrugTo1();
            nullDurationTo1.setDemographicNo(1);
            nullDurationTo1.setProviderNo("1");
            nullDurationTo1.setTakeMin(1.0f);
            nullDurationTo1.setTakeMax(2.0f);
            nullDurationTo1.setRepeats(0);
            nullDurationTo1.setPrn(false);
            nullDurationTo1.setArchived(false);
            nullDurationTo1.setLongTerm(false);
            nullDurationTo1.setNoSubstitutions(false);
            nullDurationTo1.setDuration(null);
            nullDurationTo1.setStrength(0.0005f);
            nullDurationTo1.setStrengthUnit("mg");
            Drug microDoseDomain = converter.getAsDomainObject(info, nullDurationTo1);
            assertThat(microDoseDomain.getDuration()).isNull();
            DrugTo1 roundTrippedMicroDose = converter.getAsTransferObject(info, microDoseDomain);
            assertThat(roundTrippedMicroDose.getStrength()).isEqualTo(0.0005f);
            assertThat(roundTrippedMicroDose.getStrengthUnit()).isEqualTo("mg");

            nullDurationTo1.setStrength(1.0e7f);
            nullDurationTo1.setStrengthUnit("IU");
            Drug highDoseDomain = converter.getAsDomainObject(info, nullDurationTo1);
            DrugTo1 roundTrippedHighDose = converter.getAsTransferObject(info, highDoseDomain);
            assertThat(roundTrippedHighDose.getStrength()).isEqualTo(1.0e7f);
            assertThat(roundTrippedHighDose.getStrengthUnit()).isEqualTo("IU");
        }

        @Test
        @DisplayName("should reject blank, zero, overflow, negative, or naked-decimal strengths while preserving valid units")
        void shouldRejectMalformedStrengthsAndPreserveValidUnits_whenParsingDosageOrDetails() {
            TestableDrugConverter blankUnitConverter = new TestableDrugConverter();
            blankUnitConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public DrugSearchTo1 details(String id) {
                    DrugSearchTo1 s = new DrugSearchTo1();
                    DrugSearchTo1.DrugComponentTo1 c = new DrugSearchTo1.DrugComponentTo1();
                    c.setStrength(500.0);
                    c.setUnit("   ");
                    s.addComponent(c);
                    return s;
                }
            });

            DrugTo1 target = new DrugTo1();
            Drug byBrand = new Drug();
            byBrand.setBrandName("aspirin");
            assertThat(blankUnitConverter.populateTo1Strength(target, byBrand)).isFalse();
            assertThat(target.getStrength()).isNull();

            TestableDrugConverter placeholderFirstConverter = new TestableDrugConverter();
            placeholderFirstConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public DrugSearchTo1 details(String id) {
                    DrugSearchTo1 s = new DrugSearchTo1();
                    s.addComponent(new DrugSearchTo1.DrugComponentTo1());
                    DrugSearchTo1.DrugComponentTo1 second = new DrugSearchTo1.DrugComponentTo1();
                    second.setName("INGREDIENT B");
                    second.setStrength(500.0);
                    second.setUnit("MG");
                    s.addComponent(second);
                    return s;
                }
            });
            assertThat(placeholderFirstConverter.populateTo1Strength(target, byBrand)).isFalse();

            TestableDrugConverter zeroStrengthConverter = new TestableDrugConverter();
            zeroStrengthConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public DrugSearchTo1 details(String id) {
                    DrugSearchTo1 s = new DrugSearchTo1();
                    DrugSearchTo1.DrugComponentTo1 c = new DrugSearchTo1.DrugComponentTo1();
                    c.setStrength(0.0);
                    c.setUnit("NIL");
                    s.addComponent(c);
                    return s;
                }
            });
            assertThat(zeroStrengthConverter.populateTo1Strength(new DrugTo1(), byBrand)).isFalse();

            TestableDrugConverter overflowComponentConverter = new TestableDrugConverter();
            overflowComponentConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public DrugSearchTo1 details(String id) {
                    DrugSearchTo1 s = new DrugSearchTo1();
                    DrugSearchTo1.DrugComponentTo1 c = new DrugSearchTo1.DrugComponentTo1();
                    c.setStrength(1.0e300);
                    c.setUnit("MG");
                    s.addComponent(c);
                    return s;
                }
            });
            assertThat(overflowComponentConverter.populateTo1Strength(new DrugTo1(), byBrand)).isFalse();

            TestableDrugConverter nullSearchConverter = new TestableDrugConverter();
            nullSearchConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public List<DrugSearchTo1> search(String name) {
                    return null;
                }
            });
            assertThat(nullSearchConverter.populateTo1Strength(new DrugTo1(), byBrand)).isFalse();

            TestableDrugConverter throwingDetailsConverter = new TestableDrugConverter();
            throwingDetailsConverter.setDrugLookUpManager(new MockDrugLookUpManager() {
                @Override
                public DrugSearchTo1 details(String id) {
                    throw new IllegalStateException("backend failure");
                }
            });
            assertThat(throwingDetailsConverter.populateTo1Strength(new DrugTo1(), byBrand)).isFalse();

            for (String rejectedDosage : List.of(
                    "100   200 mg",
                    "9999999999999999999999999999999999999999 mg",
                    "0.0 NIL",
                    ".5 mg",
                    ".125 mg",
                    "-5 mg",
                    "-0.5 mg",
                    "5.",
                    "25.mg",
                    "mg only",
                    "1".repeat(5_000))) {
                Drug rejected = new Drug();
                rejected.setId(100);
                rejected.setDemographicId(1);
                rejected.setDosage(rejectedDosage);
                DrugTo1 converted = converter.getAsTransferObject(info, rejected);
                assertThat(converted.getStrength()).as("dosage=%s", rejectedDosage).isNull();
                assertThat(converted.getStrengthUnit()).as("dosage=%s", rejectedDosage).isNull();
            }

            Drug compoundDosage = new Drug();
            compoundDosage.setId(103);
            compoundDosage.setDemographicId(1);
            compoundDosage.setDosage("8.0 MG / 500.0 MG");
            DrugTo1 fromCompoundDosage = converter.getAsTransferObject(info, compoundDosage);
            assertThat(fromCompoundDosage.getStrength()).isEqualTo(8.0f);
            assertThat(fromCompoundDosage.getStrengthUnit()).isEqualTo("MG /");

            Drug signedExpDosage = new Drug();
            signedExpDosage.setId(104);
            signedExpDosage.setDemographicId(1);
            signedExpDosage.setDosage("2.5e+3 mcg");
            DrugTo1 fromSignedExp = converter.getAsTransferObject(info, signedExpDosage);
            assertThat(fromSignedExp.getStrength()).isEqualTo(2500.0f);
            assertThat(fromSignedExp.getStrengthUnit()).isEqualTo("mcg");

            Drug unitEDosage = new Drug();
            unitEDosage.setId(105);
            unitEDosage.setDemographicId(1);
            unitEDosage.setDosage("400E-IU");
            DrugTo1 fromUnitE = converter.getAsTransferObject(info, unitEDosage);
            assertThat(fromUnitE.getStrength()).isEqualTo(400.0f);
            assertThat(fromUnitE.getStrengthUnit()).isEqualTo("E-IU");
        }
    }

    /**
     * Testable subclass exposing protected methods.
     */
    static class TestableDrugConverter extends DrugConverterImpl {
        void setDrugLookUpManager(DrugLookUpManager manager) {
            this.drugLookUpManager = manager;
        }

        @Override
        public DrugTo1 getAsTransferObject(LoggedInInfo info, Drug d) {
            return super.getAsTransferObject(info, d);
        }

        @Override
        public Drug getAsDomainObject(LoggedInInfo info, DrugTo1 t) {
            return super.getAsDomainObject(info, t);
        }

        @Override
        public boolean populateDrugStrength(Drug d, DrugTo1 t) {
            return super.populateDrugStrength(d, t);
        }

        @Override
        public Boolean populateTo1Strength(DrugTo1 t, Drug d) {
            return super.populateTo1Strength(t, d);
        }
    }

    /**
     * Mock DrugLookUpManager that recognizes "aspirin" as a known drug.
     */
    static class MockDrugLookUpManager extends DrugLookUpManager {

        public MockDrugLookUpManager() {
        }

        @Override
        public List<DrugSearchTo1> search(String name) {
            List<DrugSearchTo1> toReturn = new ArrayList<>();
            if ("aspirin".equals(name)) {
                DrugSearchTo1 d = new DrugSearchTo1();
                d.setName("aspirin");
                d.setId(1);
                toReturn.add(d);
            }
            return toReturn;
        }

        @Override
        public DrugSearchTo1 details(String id) {
            if ("1".equals(id)) {
                DrugSearchTo1 s = new DrugSearchTo1();
                List<DrugSearchTo1.DrugComponentTo1> components = new ArrayList<>();
                DrugSearchTo1.DrugComponentTo1 c = new DrugSearchTo1.DrugComponentTo1();
                c.setStrength(1.0);
                c.setUnit("mg");
                components.add(c);
                s.setComponents(components);
                return s;
            }
            return null;
        }
    }
}
