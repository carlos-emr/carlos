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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class MasterRecordAddressUnitTest extends CarlosWebTestBase {
    @TempDir Path folder;
    private Path archive;
    private MasterRecordAddressDirectory directory;
    private MasterRecordAddressController action;

    @BeforeEach
    void configure() {
        archive = folder.resolve("index.zip");
        directory = new MasterRecordAddressDirectory(archive);
        replaceSpringUtilsBean(MasterRecordAddressDirectory.class, directory);
        action = newController(MasterRecordAddressController.class);
        setSessionAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", mockLoggedInInfo);
        mockRequest.setMethod("POST");
        allowPrivilege("_demographic", "w");
    }

    @AfterEach
    void close() throws IOException {
        directory.close();
    }

    private void create(Map<String, String> entries) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (var entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    private void sample() throws IOException {
        String row = "G1A1A1\tQC\tQUÉBEC\t1234A RUE ÉCOLE O\n";
        create(Map.of("nar-202606-v1", "2", "QC234", row, "G1A", "G1A1A2\tQC\tQUÉBEC\t55 RUE EST\n" + row,
                "K1A", "K1A0A1\tON\tOTTAWA\t42 EXAMPLE ST W\n".repeat(15)));
    }

    @Test
    void lookupPreservesSpellingAndDistinguishesPostalAndStreetPrefixes() throws IOException {
        sample();
        var rows = directory.search("g1a 1a1", null);
        assertThat(rows).containsExactly(new MasterRecordAddressDirectory.Address(
                "1234A RUE ÉCOLE O", "QUÉBEC", "QC", "G1A 1A1"));
        assertThat(directory.search("1234a rue eco, que", "QC")).isEqualTo(rows);
        assertThat(directory.search("1234A Rue École, Montréal", "QC")).isEmpty();
        assertThat(directory.search("G1A1A1, 123", "ON")).isEqualTo(rows);
        assertThat(directory.search("G1A1A1, 55", "ON")).isEmpty();
        assertThat(directory.search("1234A rue", "ON")).isEmpty();
        assertThat(directory.search("K1A0A1", null)).hasSize(12);
    }

    @Test
    void rejectIncompleteSearchesBeforeReadingTheIndex() {
        for (String term : new String[]{null, "", "123", "13 A", "G1A", "a".repeat(121), "K1A\n0A1"}) {
            assertThatThrownBy(() -> directory.search(term, "ON")).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> directory.search("12 test", "CA-XX")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> directory.search("12 test", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unavailableIndexReturnsAnExplicitFailureAndCanBeRetried() throws IOException {
        mockRequest.setParameter("term", "G1A1A1");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        create(Map.of("G1A", "missing version"));
        assertThatThrownBy(() -> directory.search("G1A1A1", null)).isInstanceOf(IOException.class);
        create(Map.of("nar-202606-v1", "1", "G1A", "G1A1A1\tbad"));
        assertThatThrownBy(() -> directory.search("G1A1A1", null)).isInstanceOf(IOException.class);
        directory.close();
        sample();
        assertThat(directory.search("G1A1A1", null)).hasSize(1);
    }

    @Test
    void lookupRequiresPostSessionAndWritePermission() throws Exception {
        mockRequest.setMethod("GET");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        mockRequest.setMethod("POST");
        denyPrivilege("_demographic", "w");
        assertThatThrownBy(() -> PageRequests.answer(action, "execute", mockSecurityInfoManager, mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class);
        allowPrivilege("_demographic", "w");
        mockSession.clearAttributes();
        assertThatThrownBy(() -> PageRequests.answer(action, "execute", mockSecurityInfoManager, mockRequest, mockResponse))
                .isInstanceOf(SecurityException.class);
        assertThat(mockResponse.getContentAsString()).isEmpty();
    }

    @Test
    void lookupReturnsOnlyStructuredAddressDataAndBlocksCaching() throws IOException {
        sample();
        action.execute(mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        mockResponse.reset();
        mockRequest.setParameter("term", "G1A1A1");
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        assertThat(mockResponse.getHeader("Cache-Control")).contains("no-store");
        assertThat(mockResponse.getContentAsString()).isEqualTo(
                "[{\"address\":\"1234A RUE ÉCOLE O\",\"city\":\"QUÉBEC\",\"province\":\"QC\",\"postal\":\"G1A 1A1\"}]");
    }

    @Test
    void shouldCloseZipHandleAndClearIndex_whenClosedOrValidationFails() throws IOException {
        create(Map.of("G1A", "missing version"));
        try (var managed = new MasterRecordAddressDirectory(archive)) {
            assertThatThrownBy(() -> managed.search("G1A1A1", null))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("Unsupported Canadian address index");
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(managed, "index")).isNull();
        }

        sample();
        MasterRecordAddressDirectory closedDirectory;
        try (var managed = new MasterRecordAddressDirectory(archive)) {
            closedDirectory = managed;
            assertThat(managed.search("G1A1A1", null)).hasSize(1);
            assertThat(org.springframework.test.util.ReflectionTestUtils.getField(managed, "index")).isNotNull();
        }
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(closedDirectory, "index")).isNull();
        closedDirectory.close();
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(closedDirectory, "index")).isNull();
    }
}
