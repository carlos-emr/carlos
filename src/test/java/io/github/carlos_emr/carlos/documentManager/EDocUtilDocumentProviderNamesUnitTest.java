/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("documentManager")
class EDocUtilDocumentProviderNamesUnitTest extends CarlosUnitTestBase {
    private final ProviderDao providers = mock(ProviderDao.class);

    @BeforeEach
    void setUp() {
        registerMock(ProviderDao.class, providers);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 2000})
    void shouldReadBothColumnsOnce_acrossRepeatedRowsAndCategories(int rows) {
        var ids = List.of("A01 ", "02", "missing");
        when(providers.getProviderSummariesByIds(ids)).thenReturn(Map.of(
                "a01", new ProviderSummaryDTO("a01", " Kent ", " Zoë", null, "0", null),
                "02", new ProviderSummaryDTO("02", "O'Neal", "Jo", null, "1", null)));

        var names = EDocUtil.getDocumentProviderNames(List.of(
                Collections.nCopies(rows, document("A01 ", "02")),
                List.of(document("02", "missing"), document("missing", null))));

        assertThat(names).containsEntry("A01 ", "KENT, ZOË")
                .containsEntry("02", "O'NEAL, JO")
                .containsEntry("missing", "");
        verify(providers).getProviderSummariesByIds(ids);
        verifyNoMoreInteractions(providers);
    }

    @Test
    void shouldMatchSingleDocumentNames_whenStaffFieldsHaveWhitespaceOrStaffAreMissing() {
        Provider provider = new Provider();
        provider.setFirstName("  Zoë ");
        provider.setLastName("  O'Neal ");
        when(providers.getProvider("23")).thenReturn(provider);
        when(providers.getProviderSummariesByIds(List.of("23", "missing"))).thenReturn(Map.of(
                "23", new ProviderSummaryDTO("23", "  O'Neal ", "  Zoë ", null, "1", null)));

        var names = EDocUtil.getDocumentProviderNames(List.of(List.of(document("23", "missing"))));

        assertThat(names.get("23")).isEqualTo(EDocUtil.getProviderName("23")).isEqualTo("O'NEAL, ZOË");
        assertThat(names.get("missing")).isEqualTo(EDocUtil.getProviderName("missing")).isEmpty();
    }

    @Test
    void shouldSkipQuery_whenNeitherColumnHasAnId() {
        var names = EDocUtil.getDocumentProviderNames(List.of(List.of(document("", null))));
        assertThat(names.getOrDefault(null, "")).isEmpty();
        assertThat(names.getOrDefault("", "")).isEmpty();
        verifyNoInteractions(providers);
    }

    @Test
    void shouldKeepNamesFromBothBatches_whenIdentifiersCrossTheLimit() {
        var ids = IntStream.rangeClosed(1, 1001).mapToObj(Integer::toString).toList();
        var documents = ids.stream().map(id -> document(id, id)).toList();
        when(providers.getProviderSummariesByIds(ids.subList(0, 1000))).thenReturn(Map.of(
                "1", new ProviderSummaryDTO("1", "West", "Sam", null, "1", null)));
        when(providers.getProviderSummariesByIds(List.of("1001"))).thenReturn(Map.of(
                "1001", new ProviderSummaryDTO("1001", "East", "Pat", null, "1", null)));

        assertThat(EDocUtil.getDocumentProviderNames(List.of(documents)))
                .containsEntry("1", "WEST, SAM").containsEntry("1001", "EAST, PAT");
        verify(providers).getProviderSummariesByIds(ids.subList(0, 1000));
        verify(providers).getProviderSummariesByIds(List.of("1001"));
        verifyNoMoreInteractions(providers);
    }

    private static EDoc document(String creator, String responsible) {
        EDoc doc = new EDoc();
        doc.setCreatorId(creator);
        doc.setResponsibleId(responsible);
        return doc;
    }
}
