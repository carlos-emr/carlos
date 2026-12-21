/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparationSeal;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineKeys;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationNativeDto;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** Synthetic CDS medication receipts for exercising the real import evidence checks. */
public final class CdsMedicationReceiptFixture {
    private CdsMedicationReceiptFixture() {}

    static final ObjectMapper JSON = new ObjectMapper();
    public static final CdsNativeBaselineKeys KEYS =
            CdsNativeBaselineKeys.of("test", Map.of("test", new byte[32]));

    static Drug drug(int id, int patient, String dose, String dispense) {
        Drug d = new Drug();
        d.setId(id);
        d.setDemographicId(patient);
        d.setProviderNo("test");
        d.setBrandName("Test medicine");
        d.setCdsCurrentness("CURRENT");
        d.setCdsDoseText("1");
        d.setTakeMin(1f);
        d.setTakeMax(1f);
        d.setCdsProjectionIncomplete(false);
        d.setNoSubs(false);
        d.setNonAuthoritative(false);
        d.setQuantity("1");
        d.setUnit(dose);
        d.setUnitName(dispense);
        d.setRepeat(0);
        d.setSpecial("Take as directed");
        return d;
    }

    static String hash(String value) {
        return HexFormat.of()
                .formatHex(CdsImportKeys.digest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    public static MedicationReceipt receipt(
            Drug d, String dose, String dispense, boolean withBaseline, String baselineUnit)
            throws Exception {
        return receipt(d, dose, dispense, withBaseline, baselineUnit, "unitName");
    }

    static MedicationReceipt receipt(Drug d, String dose, String dispense, boolean withBaseline,
            String baselineUnit, String baselineUnitColumn) throws Exception {
        var payload = JSON.createObjectNode();
        var source = payload.putObject("source").putNull("durationDays").put("doseUnit", dose);
        if (dispense != null) source.put("quantityUnit", dispense);
        var names = List.of("demographic_no", "drugid", baselineUnitColumn);
        var columns =
                names.stream()
                        .map(n -> new CdsNativeRowDigest.Column(n, "VARCHAR", 255, 0))
                        .toList();
        var cells = new ArrayList<CdsNativeRowState.Cell>();
        for (String value :
                new String[] {
                    d.getDemographicId().toString(), d.getId().toString(), baselineUnit
                }) {
            cells.add(
                    value == null
                            ? new CdsNativeRowState.Cell(true, 0, null)
                            : new CdsNativeRowState.Cell(
                                    false,
                                    value.getBytes(StandardCharsets.UTF_8).length,
                                    hash(value)));
        }
        var row = new CdsNativeRowState("drugs", d.getId().toString(), columns, cells);
        String references =
                JSON.writeValueAsString(
                        Map.of(
                                "protocol",
                                2,
                                "refs",
                                List.of(
                                        Map.of(
                                                "table",
                                                "drugs",
                                                "id",
                                                d.getId().toString(),
                                                "digest",
                                                row.digest()))));
        String target = hash(references);
        String sealed =
                withBaseline
                        ? CdsNativeBaselineCodec.seal(references, target, List.of(row), KEYS)
                        : null;
        String type = CdsMedicationNativeDto.class.getName(),
                content = JSON.writeValueAsString(payload);
        String src = hash("source"), options = hash("options"), rules = hash("rules");
        return new MedicationReceipt(
                references,
                target,
                sealed,
                src,
                src,
                options,
                rules,
                type,
                content,
                CdsPreparationSeal.digest(type, src, options, rules, content));
    }
}
