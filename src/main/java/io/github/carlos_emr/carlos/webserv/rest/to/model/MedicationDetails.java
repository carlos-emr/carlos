/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.webserv.rest.to.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import java.io.Serializable;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import io.github.carlos_emr.carlos.utility.DoseText;

/** Opt-in REST representation. Text retains exactly what the medication record stores. */
@XmlAccessorType(XmlAccessType.FIELD)
public class MedicationDetails implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final ObjectMapper JSON = new ObjectMapper();
    // Compare the ratio separator independently of its spacing. The stored unit keeps its original spelling.
    private static final Pattern SPACE_AROUND_SLASH = Pattern.compile("(?<!\\h)\\h++(?=/)|(?<=/)\\h++");

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String cdsCurrentness;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private String cdsDoseText;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean requiresReconciliation;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private Boolean endDateRequired;

    public String getCdsCurrentness() { return cdsCurrentness; }
    public String getCdsDoseText() { return cdsDoseText; }
    public Boolean getRequiresReconciliation() { return requiresReconciliation; }
    /** An imported renewal needs an explicit end date when its recorded course cannot supply one. */
    public Boolean getEndDateRequired() { return endDateRequired; }
    /** Mark a service-generated draft so clients can echo the prompt on a write. */
    public void requireEndDateSelection() { endDateRequired = true; }

    /** Read-only context supplied by the service for an explicitly requested imported medication. */
    public void recordImportContext(String currentness, String doseText, boolean needsReview) {
        cdsCurrentness = currentness;
        cdsDoseText = doseText;
        requiresReconciliation = needsReview || Boolean.TRUE.equals(requiresReconciliation);
    }

    private String quantityText;
    private String dispenseUnit;
    private String dosageText;
    @jakarta.xml.bind.annotation.XmlTransient
    private List<Component> components;
    private transient boolean componentsSupplied;
    private boolean componentDataComplete;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
    private Boolean componentDataInvalid;

    /**
     * Constructs a {@link MedicationDetails} transfer object from stored exact medication fields and optional JSON components.
     *
     * <p>{@code componentDataComplete} is {@code true} only when {@code stored} decodes to a non-empty list where
     * every component has a name, positive numeric strength and unit. If a single ingredient and the product
     * have comparable strengths, a difference in their numeric amounts makes the list incomplete.</p>
     *
     * @param quantity String exact stored dispense quantity text, or {@code null}
     * @param dispenseUnit String exact stored dispense unit text, or {@code null}
     * @param dosage String exact stored dosage or strength text, or {@code null}
     * @param stored String JSON-encoded component array from storage, or {@code null} when no components are stored
     * @return MedicationDetails populated details object with {@code componentDataComplete} evaluated
     * A malformed historical ingredient list is signalled independently of other rows in the response.
     */
    public static MedicationDetails read(String quantity, String dispenseUnit, String dosage, String stored) {
        var details = new MedicationDetails();
        details.quantityText = quantity;
        details.dispenseUnit = dispenseUnit;
        details.dosageText = dosage;
        details.components = recordedComponents(stored);
        details.componentDataInvalid = stored != null && details.components == null ? Boolean.TRUE : null;
        details.componentDataComplete = details.components != null && !details.components.isEmpty()
                && details.components.stream().allMatch(component -> component != null
                    && component.name != null && !component.name.isBlank()
                    && hasNumericStrength(component.strength)
                    && component.unit != null && !component.unit.isBlank());
        if (hasConflictingIngredientAmount(dosage, details.components)) {
            details.componentDataComplete = false;
            details.requiresReconciliation = true;
        }
        return details;
    }

    private static boolean hasNumericStrength(String text) {
        if (text == null) return false;
        try {
            return new BigDecimal(text.strip()).signum() > 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    /**
     * Serializes {@code components} to JSON for persistence in a {@code MEDIUMTEXT} column (16,777,215 UTF-8 bytes max).
     *
     * @return String JSON representation of {@code components}, or {@code null} when {@code components} is {@code null}
     * @throws IllegalArgumentException if {@code components} contains a {@code null} entry, exceeds 16,777,215 UTF-8 bytes,
     *     or cannot be serialized to JSON
     */
    public String encodeComponents() {
        if (components == null || components.isEmpty()) return null;
        if (!readableEntries(components)) {
            throw new IllegalArgumentException("An empty medication component was supplied");
        }
        try {
            String encoded = JSON.writeValueAsString(components);
            if (encoded.getBytes(StandardCharsets.UTF_8).length > 16_777_215) {
                throw new FieldCapacityException();
            }
            return encoded;
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException("Medication components could not be encoded", error);
        }
    }

    /**
     * Projects stored quantity text to a legacy exact {@link Integer} when representable without loss.
     *
     * @param quantity String stored dispense quantity text, or {@code null}
     * @return Integer exact integer quantity, or {@code null} when {@code quantity} is {@code null}, fractional,
     *     non-numeric, or outside the 32-bit signed integer range
     */
    public static Integer wholeQuantity(String quantity) {
        if (quantity == null) return null;
        try {
            return new BigDecimal(quantity.strip()).intValueExact();
        } catch (IllegalArgumentException | ArithmeticException incompatible) {
            return null;
        }
    }

    /**
     * Verifies that an echoed legacy integer quantity does not contradict {@code quantityText}.
     *
     * @param legacyQuantity Integer legacy quantity echoed on the request, or {@code null} when omitted
     * @throws IllegalArgumentException if {@code legacyQuantity} is non-null and disagrees with {@link #wholeQuantity(String)}
     */
    public void validateQuantity(Integer legacyQuantity) {
        requireFits(quantityText, 1024);
        requireFits(dispenseUnit, 50);
        requireMediumText(dosageText);
        if (legacyQuantity != null && !legacyQuantity.equals(wholeQuantity(quantityText))) {
            throw new IllegalArgumentException("Legacy and exact medication quantities disagree");
        }
    }

    public static boolean hasReadableComponents(String stored) {
        return recordedComponents(stored) != null;
    }

    private static boolean readableEntries(List<Component> entries) {
        return entries.stream().allMatch(entry -> entry != null
                && !org.apache.commons.lang3.StringUtils.isAllBlank(entry.name, entry.strength, entry.unit));
    }

    /**
     * Returns the number of stored medication components when {@code stored} decodes to a non-empty JSON array,
     * or {@code null} when no component list is recorded or it cannot be read.
     *
     * @param stored String JSON-encoded component array from storage, or {@code null}
     * @return Integer positive component count, or {@code null} when absent, empty, or unreadable
     */
    public static Integer componentCount(String stored) {
        List<Component> decoded = recordedComponents(stored);
        return decoded == null || decoded.isEmpty() ? null : decoded.size();
    }

    /** Projects a stored dosage through the same ingredient evidence used when validating an echoed DTO. */
    public static DrugStrength legacyStrength(String dosage, String stored) {
        return projectedStrength(dosage, recordedComponents(stored));
    }

    /** Projects stored components first, then uses known product form and ingredient names when available. */
    public static DrugStrength legacyStrength(String dosage, String stored, String form, String genericName) {
        List<Component> components = recordedComponents(stored);
        return projectedDrugStrength(dosage, components, form, genericName);
    }

    /** The legacy strength unit represented by this exact dosage and its ingredient evidence. */
    public String projectedStrengthUnit() {
        return projectedStrength(dosageText, components).unit();
    }

    /** The projection of this exact drug on the legacy wire, using the same product evidence in both directions. */
    public DrugStrength projectedDrugStrength(String form, String genericName) {
        return projectedDrugStrength(dosageText, components, form, genericName);
    }

    /** Older favorites without product context have always omitted ambiguous legacy strength fields. */
    public DrugStrength projectedFavoriteStrength(String form, String name) {
        return org.apache.commons.lang3.StringUtils.isAllBlank(form, name)
                ? projectedStrength(dosageText, components) : projectedDrugStrength(form, name);
    }

    private static DrugStrength projectedDrugStrength(String dosage, List<Component> components, String form, String name) {
        if (components == null || components.isEmpty()) return DrugStrength.fromDosage(dosage, form, name);
        if (components.size() == 1 && components.getFirst() != null) {
            var ingredient = components.getFirst();
            if (org.apache.commons.lang3.StringUtils.isAllBlank(ingredient.getStrength(), ingredient.getUnit())) {
                return DrugStrength.fromDosage(dosage, form,
                        org.apache.commons.lang3.StringUtils.firstNonBlank(name, ingredient.getName()));
            }
        }
        return projectedStrength(dosage, components);
    }

    private static DrugStrength projectedStrength(String dosage, List<Component> components) {
        if (components == null || components.isEmpty()) return DrugStrength.fromDosage(dosage);
        Component first = components.getFirst();
        return DrugStrength.fromDosage(dosage, components.size(), first == null ? null : first.getUnit());
    }

    private static List<Component> recordedComponents(String stored) {
        if (stored == null || stored.isBlank()) return null;
        try {
            List<Component> decoded = JSON.readerFor(new TypeReference<List<Component>>() {})
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue(stored);
            return decoded != null && readableEntries(decoded) ? decoded : null;
        } catch (JsonProcessingException invalid) {
            return null;
        }
    }

    /**
     * Verifies that echoed legacy single-ingredient strength fields do not contradict {@code dosageText}.
     *
     * @param legacyStrength Float legacy numeric strength echoed on the request, or {@code null} when omitted
     * @param legacyUnit String legacy strength unit echoed on the request, or {@code null} when omitted
     * @throws IllegalArgumentException if either non-null legacy field disagrees with the leading strength projected from {@code dosageText}
     */
    public void validateStrength(Float legacyStrength, String legacyUnit) {
        validateStrength(legacyStrength, legacyUnit, projectedStrength(dosageText, components));
    }

    /** Verifies an echoed strength against its original drug or favourite projection. */
    public void validateStrength(Float legacyStrength, String legacyUnit, DrugStrength projected) {
        validateStrength(legacyStrength, legacyUnit, projected, dosageText, components);
    }

    /** Applies the same validation to a replacement whose stored ingredients have been restored. */
    public static void validateRecordedDrugStrength(String dosage, String stored, String form, String genericName,
            Float legacyStrength, String legacyUnit) {
        List<Component> components = recordedComponents(stored);
        validateStrength(legacyStrength, legacyUnit, projectedDrugStrength(dosage, components, form, genericName),
                dosage, components);
    }

    private static void validateStrength(Float legacyStrength, String legacyUnit, DrugStrength projected,
            String dosageText, List<Component> components) {
        projected.requireMatchingEcho(legacyStrength, legacyUnit);
        if (hasConflictingIngredientAmount(dosageText, components)) {
            throw new IllegalArgumentException("Ingredient and product strengths disagree");
        }
    }

    private static boolean hasConflictingIngredientAmount(String dosageText, List<Component> components) {
        if (dosageText == null || components == null || components.size() != 1) return false;
        Component ingredient = components.getFirst();
        if (ingredient == null || org.apache.commons.lang3.StringUtils.isAnyBlank(ingredient.strength, ingredient.unit)) return false;
        String dosage = dosageText.strip();
        String amount = ingredient.strength.strip();
        int end = DoseText.numberEnd(dosage, 0);
        if (end == 0 || !DrugStrength.sameIdentityText(comparisonUnit(dosage.substring(end)), comparisonUnit(ingredient.unit))
                || DoseText.numberEnd(amount, 0) != amount.length()) return false;
        try {
            return new BigDecimal(dosage.substring(0, end)).compareTo(new BigDecimal(amount)) != 0;
        } catch (NumberFormatException unrepresentableExponent) {
            return true;
        }
    }

    private static String comparisonUnit(String unit) {
        return SPACE_AROUND_SLASH.matcher(unit).replaceAll("");
    }

    /** Refuses explicit fields that cannot be represented in the installed database. */
    public static String requireFits(String text, int limit) {
        if (text != null) {
            if (text.codePointCount(0, text.length()) > limit) throw new FieldCapacityException();
            com.google.common.base.Utf8.encodedLength(text);
        }
        return text;
    }

    /** MEDIUMTEXT is limited to 16,777,215 UTF-8 bytes, including four-byte characters. */
    public static String requireMediumText(String text) {
        if (text == null) return null;
        int bytes = 0;
        for (int offset = 0; offset < text.length(); ) {
            int point = text.codePointAt(offset);
            if (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE)
                throw new IllegalArgumentException("Medication text contains invalid Unicode");
            bytes += point < 0x80 ? 1 : point < 0x800 ? 2 : point < 0x10000 ? 3 : 4;
            if (bytes > 16_777_215) throw new FieldCapacityException();
            offset += Character.charCount(point);
        }
        return text;
    }

    /** A clinical field exceeds its storage capacity. No submitted value is included in the error. */
    public static final class FieldCapacityException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public FieldCapacityException() { super("Medication text exceeds its storage capacity"); }
    }

    public String getQuantityText() { return quantityText; }
    public void setQuantityText(String quantityText) { this.quantityText = quantityText; }
    public String getDispenseUnit() { return dispenseUnit; }
    public void setDispenseUnit(String dispenseUnit) { this.dispenseUnit = dispenseUnit; }
    public String getDosageText() { return dosageText; }
    public void setDosageText(String dosageText) { this.dosageText = dosageText; }
    @JsonProperty("components")
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    @XmlElementWrapper(name = "components")
    @XmlElement(name = "component")
    public List<Component> getComponents() { return components; }
    @com.fasterxml.jackson.annotation.JsonSetter("components")
    public void setComponents(List<Component> components) {
        this.components = components;
        componentsSupplied = true;
    }
    /** Whether this request explicitly supplied an ingredient list or clear. */
    public boolean componentsWereSupplied() { return componentsSupplied || components != null; }
    public boolean isComponentDataInvalid() { return Boolean.TRUE.equals(componentDataInvalid); }
    public boolean isComponentDataComplete() { return componentDataComplete; }

    /**
     * Single active ingredient entry in an opt-in {@link MedicationDetails} payload, preserving exact recorded
     * ingredient name, strength text, and unit text.
     */
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Component implements Serializable {
        private static final long serialVersionUID = 1L;
        private String name;
        private String strength;
        private String unit;

        /** Creates an empty component for JAXB/Jackson deserialization. */
        public Component() {}

        /**
         * Creates a component with the supplied ingredient name, strength text, and unit.
         *
         * @param name String ingredient name, or {@code null}
         * @param strength String exact strength text, or {@code null}
         * @param unit String strength unit text, or {@code null}
         */
        public Component(String name, String strength, String unit) {
            this.name = name;
            this.strength = strength;
            this.unit = unit;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getStrength() { return strength; }
        public void setStrength(String strength) { this.strength = strength; }
        public String getUnit() { return unit; }
        public void setUnit(String unit) { this.unit = unit; }
    }
}
