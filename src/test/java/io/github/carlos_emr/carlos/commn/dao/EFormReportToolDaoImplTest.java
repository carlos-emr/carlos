/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.commn.model.EFormValue;

@Tag("unit")
@Tag("fast")
@DisplayName("EFormReportToolDaoImpl unit tests")
class EFormReportToolDaoImplTest {

    private EFormReportToolDaoImpl dao;
    private EntityManager mockEntityManager;

    @BeforeEach
    void setUp() throws Exception {
        dao = new EFormReportToolDaoImpl();
        mockEntityManager = mock(EntityManager.class);

        java.lang.reflect.Field entityManagerField = AbstractDaoImpl.class.getDeclaredField("entityManager");
        entityManagerField.setAccessible(true);
        entityManagerField.set(dao, mockEntityManager);
    }

    @Test
    @DisplayName("should accept identifier when it contains only letters digits and underscores")
    void shouldAcceptIdentifier_whenAllowedCharactersOnly() {
        assertThat(EFormReportToolDaoImpl.validateIdentifier("ERT_report_2026", "report tool table name"))
                .isEqualTo("ERT_report_2026");
    }

    @Test
    @DisplayName("should reject identifier when it contains whitespace comments or punctuation")
    void shouldRejectIdentifier_whenWhitespaceCommentsOrPunctuationPresent() {
        assertThatThrownBy(() -> EFormReportToolDaoImpl.validateIdentifier("foo /*", "report tool table name"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid report tool table name");

        assertThatThrownBy(() -> EFormReportToolDaoImpl.validateIdentifier("foo;drop", "report tool table name"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> EFormReportToolDaoImpl.validateIdentifier("foo bar", "report tool table name"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> EFormReportToolDaoImpl.validateIdentifier("foo`bar", "report tool table name"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should reject report tool name before creating table SQL")
    void shouldRejectReportToolName_beforeCreatingTableSql() {
        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("foo /*");

        assertThatThrownBy(() -> dao.addNew(reportTool, new EForm(), Collections.emptyList(), "101"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid report tool name");

        verifyNoInteractions(mockEntityManager);
    }

    @Test
    void shouldRejectFieldName_beforeCreatingTableSql() {
        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("report_2026");

        assertThatThrownBy(() -> dao.addNew(reportTool, new EForm(), List.of("safe_field", "existing-field"), "101"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid eForm field name: only letters, digits, and underscores are allowed.");

        verifyNoInteractions(mockEntityManager);
        assertThat(reportTool.getTableName()).isNull();
    }

    @Test
    void shouldCreateTable_whenFieldNamesAreIdentifiers() {
        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("report_2026");
        Query query = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(query);

        dao.addNew(reportTool, new EForm(), List.of("safe_field", "answer_2"), "101");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).startsWith("CREATE TABLE " + reportTool.getTableName())
                .contains(",`safe_field` text", ",`answer_2` text");
        verify(query).executeUpdate();
        verify(mockEntityManager).persist(reportTool);
    }

    @Test
    void shouldNameColumnsAfterTheWholeField_upToTheDatabaseLimit() {
        String longName = "patientReportedMedicationHistoryFirst";
        String veryLongName = "clinic_" + "x".repeat(80);
        Query query = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(query);
        EFormReportTool created = new EFormReportTool();
        created.setName("safe");

        dao.addNew(created, new EForm(), List.of(longName, "patientReportedMedicationHisto",
                veryLongName, veryLongName + "y", "Clinic_" + "x".repeat(57)), "101");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).endsWith(",`" + longName + "` text,`patientReportedMedicationHisto` text,`clinic_"
                + "x".repeat(57) + "` text)");
    }

    /** A report table made while field names were stored cut at 30 characters must still take new forms. */
    @Test
    void shouldJoinTheAnswers_whenFieldsShareAShortColumn() {
        Query query = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(query);
        EFormReportTool older = new EFormReportTool();
        older.setName("safe");
        older.setTableName("ERT_safe12345670");

        dao.populateReportTableItem(older, Set.of("patientReportedMedicationHisto", "note"), List.of(
                buildValue("patientReportedMedicationHistoryFirst", "ONE"), buildValue("note", null),
                buildValue("patientReportedMedicationHistorySecond", "TWO"),
                buildValue("patientReportedMedicationHistoryThird", null)), 7, 21, new Date(0L), "101");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).contains("dateCreated, `note`, `patientReportedMedicationHisto`)")
                .endsWith("now(), ?5, ?6)");
        verify(query).setParameter(5, null);
        verify(query).setParameter(6, "ONE; TWO");
    }

    @Test
    @DisplayName("should reject persisted table name before counting records")
    void shouldRejectPersistedTableName_beforeCountingRecords() {
        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setTableName("ERT_safe /*");

        assertThatThrownBy(() -> dao.getNumRecords(reportTool))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid report tool table name");

        verifyNoInteractions(mockEntityManager);
    }

    @Test
    @DisplayName("should preserve legacy literal null when source provider number is null")
    void shouldPreserveLegacyLiteralNull_whenSourceProviderNumberIsNull() {
        Query mockQuery = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(mockQuery);

        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("safe");
        reportTool.setTableName("ERT_safe12345670");

        dao.populateReportTableItem(reportTool, Set.of("field_one"), Collections.singletonList(buildValue("field_one", "value-one")),
                7, 21, new Date(0L), null);

        // Provider number is bound as a parameter (?4), not concatenated into the SQL text (the
        // SQL-injection hardening from #1806). A null source provider number maps to the legacy
        // "null" sentinel so historical report rows keep a non-null value.
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue()).doesNotContain("'null'");
        verify(mockQuery).setParameter(4, "null");
    }

    @Test
    @DisplayName("should preserve non null provider number when populating report table")
    void shouldPreserveProviderNumber_whenSourceProviderNumberIsPresent() {
        Query mockQuery = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(mockQuery);

        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("safe");
        reportTool.setTableName("ERT_safe12345670");

        dao.populateReportTableItem(reportTool, Set.of("field_one"), Collections.singletonList(buildValue("field_one", "value-one")),
                7, 21, new Date(0L), "P12345");

        // Provider number is bound as a parameter (?4), not concatenated into the SQL text.
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sqlCaptor.capture());
        assertThat(sqlCaptor.getValue()).doesNotContain("'P12345'").doesNotContain("'null'");
        verify(mockQuery).setParameter(4, "P12345");
    }

    @Test
    void shouldRefuseUnrelatedTable_beforeResettingLatestFlags() {
        var report = new EFormReportTool();
        report.setName("expected");
        when(mockEntityManager.find(EFormReportTool.class, 42)).thenReturn(report);
        for (String table : java.util.List.of("another_table", "ERT_unrelated12345670", "ERT_expected0123456X")) {
            report.setTableName(table);
            assertThatThrownBy(() -> dao.markLatest(42)).isInstanceOf(IllegalArgumentException.class);
        }
        verify(mockEntityManager, org.mockito.Mockito.never()).createNativeQuery(anyString());
    }

    @Test
    void shouldExcludeFixedMetadataColumns_whenCreatingReportTable() {
        EFormReportTool reportTool = new EFormReportTool();
        reportTool.setName("report_meta");
        Query query = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(query);

        dao.addNew(reportTool, new EForm(), List.of(
                "id", "FDID", "demographicNo", "dateFormCreated", "providerNo", "eft_latest", "DateCreated", "custom_answer"), "101");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue()).endsWith("dateCreated timestamp NOT NULL ,`custom_answer` text)");
    }

    @Test
    void shouldSkipMetadataAndUnknownColumns_whenPopulatingReportTableItem() {
        Query query = mock(Query.class);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(query);
        EFormReportTool report = new EFormReportTool();
        report.setName("safe");
        report.setTableName("ERT_safe12345670");

        dao.populateReportTableItem(
                report,
                Set.of("id", "fdid", "demographicNo", "dateFormCreated", "providerNo", "eft_latest", "dateCreated", "known_field"),
                List.of(
                        buildValue("ID", "999"),
                        buildValue("providerNo", "spoof"),
                        buildValue("unknown_field", "dropped"),
                        buildValue("known_field", "kept")),
                7, 21, new Date(0L), "101");

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(mockEntityManager).createNativeQuery(sql.capture());
        assertThat(sql.getValue())
                .contains("dateCreated, `known_field`)")
                .doesNotContain("`ID`", "`providerNo`", "`unknown_field`")
                .endsWith("now(), ?5)");
        verify(query).setParameter(5, "kept");
    }

    private static EFormValue buildValue(String varName, String varValue) {
        EFormValue value = new EFormValue();
        value.setVarName(varName);
        value.setVarValue(varValue);
        return value;
    }
}
