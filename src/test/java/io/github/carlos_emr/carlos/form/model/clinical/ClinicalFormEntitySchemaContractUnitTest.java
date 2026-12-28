/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model.clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.ClinicalFormType;
import io.github.carlos_emr.carlos.form.ClinicalFormType.ProvinceScope;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Verifies every generated single-table clinical form entity against the published Ontario and
 * British Columbia MariaDB schema contracts and checks that every {@link ClinicalFormColumn}
 * record reads and writes its own field without touching any other field (issue #5693).
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("Clinical form entities match ON/BC MariaDB schema contracts")
class ClinicalFormEntitySchemaContractUnitTest {
    private static final Path ON_CONTRACT = Path.of("database/mysql/schema-contract/on.json");
    private static final Path BC_CONTRACT = Path.of("database/mysql/schema-contract/bc.json");
    private static final Map<ProvinceScope, Path> DDL_SOURCES = Map.of(
            ProvinceScope.COMMON, Path.of("database/mysql/migration/common/V1__baseline_schema.sql"),
            ProvinceScope.ONTARIO_ONLY, Path.of("database/mysql/migration/on/V1.0.1__on_schema.sql"),
            ProvinceScope.BC_ONLY, Path.of("database/mysql/migration/bc/V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql"));
    private static final Pattern COLUMN_LINE = Pattern.compile("^\\s*`([^`]++)`\\s++(\\S++)");

    private record ContractColumn(String name, String type, String nullable) { }

    private static Map<String, Map<String, ContractColumn>> onTables;
    private static Map<String, Map<String, ContractColumn>> bcTables;

    @BeforeAll
    static void loadContracts() throws IOException {
        onTables = readContract(ON_CONTRACT);
        bcTables = readContract(BC_CONTRACT);
    }

    static Stream<Arguments> clinicalForms() {
        return ClinicalForms.all().stream().map(type -> Arguments.of(type.formClass(), type));
    }

    private static Map<String, Map<String, ContractColumn>> readContract(Path path) throws IOException {
        JsonNode root = new ObjectMapper().readTree(path.toFile());
        Map<String, Map<String, ContractColumn>> tables = new LinkedHashMap<>();
        for (JsonNode row : root.path("schema").path("columns")) {
            String table = row.get(0).asText();
            String column = row.get(1).asText();
            String type = row.get(2).asText().toLowerCase(Locale.ROOT);
            String nullable = row.get(3).asText();
            tables.computeIfAbsent(table, k -> new LinkedHashMap<>())
                    .put(column, new ContractColumn(column, type, nullable));
        }
        return tables;
    }

    private static List<String> physicalOrder(ProvinceScope scope, String table) throws IOException {
        String sql = Files.readString(DDL_SOURCES.get(scope), StandardCharsets.UTF_8);
        Pattern tablePattern = Pattern.compile(
                "CREATE TABLE (?:IF NOT EXISTS )?`" + Pattern.quote(table) + "` \\((.*?)\\n\\)",
                Pattern.DOTALL);
        Matcher match = tablePattern.matcher(sql);
        assertThat(match.find()).as("CREATE TABLE of %s in %s", table, DDL_SOURCES.get(scope)).isTrue();
        List<String> order = new ArrayList<>();
        for (String line : match.group(1).split("\n")) {
            if (!line.strip().startsWith("`")) {
                continue;
            }
            Matcher col = COLUMN_LINE.matcher(line);
            assertThat(col.find()).as("column line %s", line).isTrue();
            order.add(col.group(1));
        }
        return order;
    }

    private static Map<String, Field> mappedFields(Class<?> clazz) {
        Map<String, Field> fields = new LinkedHashMap<>();
        for (Field field : clazz.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                assertThat(fields.put(column.name(), field))
                        .as("duplicate @Column %s on %s", column.name(), clazz.getSimpleName())
                        .isNull();
            } else {
                assertThat(Modifier.isStatic(field.getModifiers()))
                        .as("unmapped instance field %s on %s", field.getName(), clazz.getSimpleName())
                        .isTrue();
            }
        }
        return fields;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("clinicalForms")
    void shouldMapEveryContractColumnOnce_withExactPhysicalTypeAndOrder(String formClass, ClinicalFormType<?> type)
            throws Exception {
        Class<?> entity = type.entity();
        assertThat(entity.getAnnotation(Entity.class)).isNotNull();
        assertThat(entity.getAnnotation(Table.class).name()).isEqualTo(type.table());

        Map<String, ContractColumn> contract = switch (type.provinceScope()) {
            case COMMON -> {
                assertThat(onTables).containsKey(type.table());
                assertThat(bcTables).containsKey(type.table());
                assertThat(onTables.get(type.table())).as("ON and BC contracts agree for %s", type.table())
                        .isEqualTo(bcTables.get(type.table()));
                yield onTables.get(type.table());
            }
            case ONTARIO_ONLY -> {
                assertThat(onTables).containsKey(type.table());
                assertThat(bcTables).doesNotContainKey(type.table());
                yield onTables.get(type.table());
            }
            case BC_ONLY -> {
                assertThat(bcTables).containsKey(type.table());
                assertThat(onTables).doesNotContainKey(type.table());
                yield bcTables.get(type.table());
            }
        };

        Map<String, Field> headerFields = mappedFields(entity.getSuperclass());
        Map<String, Field> bodyFields = mappedFields(entity);

        List<String> order = physicalOrder(type.provinceScope(), type.table());
        assertThat(order).containsExactlyInAnyOrderElementsOf(contract.keySet());
        assertThat(headerFields.keySet()).as("header columns of %s", type.table())
                .allMatch(contract::containsKey);

        List<String> expectedBody = order.stream().filter(name -> !headerFields.containsKey(name)).toList();
        assertThat(bodyFields.keySet()).as("mapped answer columns of %s in physical order", type.table())
                .containsExactlyElementsOf(expectedBody);
        assertThat(type.columns()).extracting(ClinicalFormColumn::name)
                .containsExactlyElementsOf(expectedBody);

        for (String colName : expectedBody) {
            ContractColumn physical = contract.get(colName);
            Field field = bodyFields.get(colName);
            Column annotation = field.getAnnotation(Column.class);
            assertThat(physical.nullable()).as("%s.%s nullable", type.table(), colName).isEqualTo("YES");
            assertThat(annotation.columnDefinition()).as("%s.%s columnDefinition", type.table(), colName)
                    .isEqualTo(physical.type());
            Class<?> expectedJava = switch (physical.type()) {
                case "tinyint(1)" -> Byte.class;
                case "date" -> Date.class;
                default -> String.class;
            };
            assertThat(field.getType()).as("%s.%s Java type", type.table(), colName).isEqualTo(expectedJava);
            if (expectedJava == Date.class) {
                assertThat(field.getAnnotation(Temporal.class).value()).isEqualTo(TemporalType.DATE);
            } else if (expectedJava == String.class) {
                assertThat(physical.type()).matches("(varchar|char|int)\\(\\d+\\)|text|mediumtext|longtext");
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("clinicalForms")
    void shouldBindEveryColumnRecord_toItsOwnEntityField(String formClass, ClinicalFormType<?> type)
            throws Exception {
        assertBindings(type);
    }

    private static <E extends ClinicalFormEntity> void assertBindings(ClinicalFormType<E> type) throws Exception {
        Map<String, Field> fields = mappedFields(type.entity());
        for (Field field : fields.values()) {
            field.setAccessible(true);
        }
        for (ClinicalFormColumn<E> column : type.columns()) {
            E form = type.factory().get();
            Object written = switch (column) {
                case ClinicalFormColumn.Checkbox<E> checkbox -> {
                    checkbox.writer().accept(form, (byte) 1);
                    yield checkbox.reader().apply(form);
                }
                case ClinicalFormColumn.Text<E> text -> {
                    text.writer().accept(form, "12345");
                    yield text.reader().apply(form);
                }
                case ClinicalFormColumn.Day<E> day -> {
                    day.writer().accept(form, new Date(0));
                    yield day.reader().apply(form);
                }
            };
            assertThat(written).as("%s.%s read back", type.table(), column.name()).isNotNull();
            for (Map.Entry<String, Field> entry : fields.entrySet()) {
                Object value = entry.getValue().get(form);
                if (entry.getKey().equals(column.name())) {
                    assertThat(value).as("%s.%s writes its own field", type.table(), column.name()).isEqualTo(written);
                } else {
                    assertThat(value).as("%s.%s leaves %s untouched", type.table(), column.name(), entry.getKey())
                            .isNull();
                }
            }
        }
    }

    @Test
    void shouldMapAllFourHeaderSuperclasses_withAccurateKeyTypesAndNames() {
        assertThat(mappedFields(StandardClinicalForm.class).keySet())
                .containsExactlyInAnyOrderElementsOf(Set.of("ID", "demographic_no", "provider_no", "formCreated", "formEdited"));
        assertThat(mappedFields(ProviderlessClinicalForm.class).keySet())
                .containsExactlyInAnyOrderElementsOf(Set.of("ID", "demographic_no", "formCreated", "formEdited"));
        assertThat(mappedFields(MentalHealthStatutoryForm.class).keySet())
                .containsExactlyInAnyOrderElementsOf(Set.of("id", "demographic_no", "formCreated", "formEdited"));
        assertThat(mappedFields(BigIntClinicalForm.class).keySet())
                .containsExactlyInAnyOrderElementsOf(Set.of("id", "demographic_no", "provider_no", "formCreated", "formEdited"));

        FormAdfV2 standard = new FormAdfV2();
        standard.bindHeader(10, 99, null, new Date());
        assertThat(standard.hasProviderColumn()).isTrue();
        assertThat(standard.hasBigIntDemographicNo()).isFalse();
        assertThat(standard.hasBigIntId()).isFalse();
        assertThat(standard.idColumnName()).isEqualTo("ID");
        assertThat(standard.demographicNoValue()).isEqualTo(10);
        assertThat(standard.providerNoValue()).isEqualTo(99);

        FormPositionHazard providerless = new FormPositionHazard();
        providerless.bindHeader(11, 99, null, new Date());
        assertThat(providerless.hasProviderColumn()).isFalse();
        assertThat(providerless.providerNoValue()).isNull();
        assertThat(providerless.idColumnName()).isEqualTo("ID");

        FormMentalHealthForm1 statutory = new FormMentalHealthForm1();
        statutory.bindHeader(12, 99, null, new Date());
        assertThat(statutory.hasProviderColumn()).isFalse();
        assertThat(statutory.hasBigIntDemographicNo()).isTrue();
        assertThat(statutory.hasBigIntId()).isFalse();
        assertThat(statutory.idColumnName()).isEqualTo("id");
        assertThat(statutory.demographicNoValue()).isEqualTo(12);

        FormDischargeSummary bigInt = new FormDischargeSummary();
        bigInt.bindHeader(13, 99, null, new Date());
        assertThat(bigInt.hasProviderColumn()).isTrue();
        assertThat(bigInt.hasBigIntDemographicNo()).isTrue();
        assertThat(bigInt.hasBigIntId()).isTrue();
        assertThat(bigInt.idColumnName()).isEqualTo("id");
        assertThat(bigInt.demographicNoValue()).isEqualTo(13);
        assertThat(bigInt.providerNoValue()).isEqualTo(99);
    }
}
