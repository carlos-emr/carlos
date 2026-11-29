/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

import java.util.Hashtable;
import java.util.Vector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

/**
 * {@link RxDrugRef#getDrugByDIN} reads every way DrugRef says "no product carries this DIN" as
 * {@code null}, so Rx Info falls back to its name search, and logs nothing for it (#5006).
 *
 * @since 2026-10-18
 */
@Tag("unit")
@DisplayName("DrugRef DIN lookup")
class RxDrugRefDinLookupUnitTest {
    private static final String ENDPOINT = "http://localhost/drugref2/DrugrefService";

    private static Object lookup(Object answer) throws Exception {
        try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> when(client.execute(eq("get_drug_by_DIN"), any())).thenReturn(answer))) {
            return new RxDrugRef(ENDPOINT).getDrugByDIN("00000000", Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should read an empty array for an unknown DIN as not found, logging nothing")
    void shouldReturnNull_whenDrugRefAnswersEmptyArray() throws Exception {
        try (LogCapture logs = LogCapture.forLogger(RxDrugRef.class)) {
            assertThat(lookup(new Vector<>())).isNull();
            assertThat(logs.messages()).isEmpty();
        }
    }

    @Test
    @DisplayName("should read the empty string an older DrugRef sends for a null answer as not found")
    void shouldReturnNull_whenDrugRefAnswersEmptyString() throws Exception {
        assertThat(lookup("")).isNull();
        assertThat(lookup(null)).isNull();
    }

    @Test
    @DisplayName("should return the product of a known DIN")
    void shouldReturnProduct_whenDinIsKnown() throws Exception {
        Hashtable<String, Object> product = new Hashtable<>();
        product.put("name", "SYNTHETIC PRODUCT");
        Vector<Hashtable<String, Object>> answer = new Vector<>();
        answer.add(product);
        assertThat(lookup(answer)).isSameAs(product);
    }

    @Test
    @DisplayName("should keep any other answer shape a failure")
    void shouldThrow_whenDrugRefAnswersUnexpectedShape() {
        assertThatThrownBy(() -> lookup("not a list"))
                .hasMessageContaining("unexpected get_drug_by_DIN answer (String)");
        assertThatThrownBy(() -> lookup(new Hashtable<>()))
                .hasMessageContaining("unexpected get_drug_by_DIN answer (Hashtable)");
    }

    @Test
    @DisplayName("should read empty string, null, empty array, and known records from get_drug_2 and get_generic_name")
    void shouldReturnNullOrRecord_whenGetDrug2OrGetGenericNameAnswersExpectedWireValue() throws Exception {
        for (Object emptyWire : new Object[]{"", null, new Vector<>()}) {
            try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                    (client, _) -> {
                        when(client.execute(eq("get_drug_2"), any())).thenReturn(emptyWire);
                        when(client.execute(eq("get_generic_name"), any())).thenReturn(emptyWire);
                    })) {
                RxDrugRef drugRef = new RxDrugRef(ENDPOINT);
                assertThat(drugRef.getDrug2("99999", Boolean.TRUE)).isNull();
                assertThat(drugRef.getGenericName("99999")).isNull();
            }
        }

        Hashtable<String, Object> expectedRecord = new Hashtable<>();
        expectedRecord.put("name", "ACETAMINOPHEN");
        Vector<Hashtable<String, Object>> populatedWire = new Vector<>();
        populatedWire.add(expectedRecord);
        try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> {
                    when(client.execute(eq("get_drug_2"), any())).thenReturn(populatedWire);
                    when(client.execute(eq("get_generic_name"), any())).thenReturn(populatedWire);
                })) {
            RxDrugRef drugRef = new RxDrugRef(ENDPOINT);
            assertThat(drugRef.getDrug2("26746", Boolean.TRUE)).isSameAs(expectedRecord);
            assertThat(drugRef.getGenericName("26746")).isSameAs(expectedRecord);
        }
    }

    @Test
    @DisplayName("should reject unexpected non-list, null-record, or non-table wire shapes from get_drug_2 and get_generic_name")
    void shouldThrow_whenGetDrug2OrGetGenericNameAnswersUnexpectedWireShape() {
        Vector<Object> badRecordList = new Vector<>();
        badRecordList.add("unexpected-element");
        Vector<Object> nullRecordList = new Vector<>();
        nullRecordList.add(null);

        try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> {
                    when(client.execute(eq("get_drug_2"), any())).thenReturn("unexpected-scalar");
                    when(client.execute(eq("get_generic_name"), any())).thenReturn(badRecordList);
                })) {
            RxDrugRef drugRef = new RxDrugRef(ENDPOINT);
            assertThatThrownBy(() -> drugRef.getDrug2("42", Boolean.TRUE))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected get_drug_2 answer (String)");
            assertThatThrownBy(() -> drugRef.getGenericName("42"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected get_generic_name record (String)");
        }

        try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> when(client.execute(eq("get_drug_2"), any())).thenReturn(nullRecordList))) {
            RxDrugRef drugRef = new RxDrugRef(ENDPOINT);
            assertThatThrownBy(() -> drugRef.getDrug2("42", Boolean.TRUE))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected get_drug_2 record (null)");
        }
    }

    @Test
    @DisplayName("should fail closed when search procedures return fault-code-0 null or non-list wire shapes")
    void shouldThrow_whenSearchProceduresReturnFaultOrNonVectorWireValue() throws Exception {
        Vector<Hashtable<String, Object>> validVector = new Vector<>();
        try (MockedConstruction<SimpleXmlRpcClient> _ = mockConstruction(SimpleXmlRpcClient.class,
                (client, _) -> {
                    when(client.execute(eq("list_search_element3"), any()))
                            .thenThrow(new XmlRpcFaultException(0, "database unavailable"));
                    when(client.execute(eq("list_search_element3_right"), any())).thenReturn(validVector);
                    when(client.execute(eq("list_search_element2"), any()))
                            .thenThrow(new XmlRpcFaultException(0, "database unavailable"));
                    when(client.execute(eq("list_search_element_route"), any())).thenReturn("");
                    when(client.execute(eq("list_search_element"), any())).thenReturn("");
                    when(client.execute(eq("list_brands_from_element"), any())).thenReturn(new Hashtable<>());
                })) {
            RxDrugRef drugRef = new RxDrugRef(ENDPOINT);
            assertThatThrownBy(() -> drugRef.list_drug_element3("acetaminophen", false))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("list_search_element3");
            assertThat(drugRef.list_drug_element3("acetaminophen", true)).isSameAs(validVector);
            assertThatThrownBy(() -> drugRef.list_drug_element2("acetaminophen"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("list_search_element2");
            assertThatThrownBy(() -> drugRef.list_drug_element_route("acetaminophen", "ORAL"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected list_search_element_route answer (String)");
            assertThatThrownBy(() -> drugRef.list_drug_element("acetaminophen"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected list_search_element answer (String)");
            assertThatThrownBy(() -> drugRef.list_brands_from_element("42"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("unexpected list_brands_from_element answer (Hashtable)");
        }
    }
}
