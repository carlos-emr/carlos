/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.dhdr.dto.EmrMedicationRecord;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The patient's prescriptions in CARLOS for the EMR side of the DHDR comparative views
 * (DHDR05.02), current and past, most recent first.
 *
 * <p>Archived prescriptions are included and marked, because a comparison with a dispensing
 * history needs them; the page can limit the list to current ones. A deleted prescription, one
 * entered in error for example, is no part of the patient's medication history and is left out,
 * as it is from CARLOS's other medication summaries. Free-text notes kept in the medication list
 * are not prescriptions and are left out too. A prescription is current when it is not archived
 * and is long-term or has not passed its end date.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class DhdrEmrMedicationLoader {

    /** The most prescriptions listed; a longer record is cut, the most recent kept. */
    static final int MAX_RECORDS = 1_000;

    /** Bare numeric fraction or range without a unit ("1/2", "500/125", "500-1000", "2.5-5"). */
    private static final Pattern BARE_AMOUNT = Pattern.compile(
            "\\d++(?:\\.\\d++)?+(?:\\h++\\d++/\\d++|/\\d++(?:\\.\\d++)?+|\\h*+[-\\u2013]\\h*+\\d++(?:\\.\\d++)?+(?:/\\d++(?:\\.\\d++)?+)?+)");

    private final DrugDao drugDao;
    private final ProviderDao providerDao;
    private final ZoneId zone;

    /**
     * @param drugDao     DrugDao reads the prescriptions
     * @param providerDao ProviderDao reads the prescribers' names
     */
    @Autowired
    public DhdrEmrMedicationLoader(DrugDao drugDao, ProviderDao providerDao) {
        this(drugDao, providerDao, ZoneId.systemDefault());
    }

    DhdrEmrMedicationLoader(DrugDao drugDao, ProviderDao providerDao, ZoneId zone) {
        this.drugDao = Objects.requireNonNull(drugDao, "drugDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    /**
     * @param demographicNo int the patient
     * @return List&lt;EmrMedicationRecord&gt; the prescriptions, most recent first
     */
    public List<EmrMedicationRecord> load(int demographicNo) {
        List<Drug> drugs = drugDao.findByDemographicIdOrderByDate(demographicNo, null);
        List<EmrMedicationRecord> records = new ArrayList<>();
        if (drugs == null) {
            return records;
        }
        Map<String, String> prescribers = new HashMap<>();
        for (Drug drug : drugs) {
            if (drug == null || drug.isDeleted() || Boolean.TRUE.equals(drug.isCustomNote())) {
                continue;
            }
            records.add(toRecord(drug, prescriberName(drug, prescribers)));
        }
        // Item a decides the order: the written date, else the start date. The query orders by
        // start date only, so the list is sorted again; the sort is stable, and a record with no
        // date goes last.
        records.sort(Comparator.comparing(EmrMedicationRecord::prescribedDate,
                Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder())).reversed());
        return records.size() > MAX_RECORDS ? new ArrayList<>(records.subList(0, MAX_RECORDS)) : records;
    }

    EmrMedicationRecord toRecord(Drug drug, String prescriber) {
        Date prescribed = drug.getWrittenDate() != null ? drug.getWrittenDate() : drug.getRxDate();
        String unitName = text(drug.getUnitName());
        return new EmrMedicationRecord(
                prescribed == null ? null : toLocalDate(prescribed),
                text(drug.getRegionalIdentifier()),
                firstText(drug.getBrandName(), drug.getGenericName(), drug.getCustomName()),
                text(drug.getGenericName()),
                strength(drug.getDosage(), drug.getUnit()),
                dose(drug),
                frequency(drug),
                joined(drug.getDuration(), drug.getDurUnit()),
                joined(drug.getQuantity(), unitName),
                drug.getRepeat(),
                drug.getRefillDuration(),
                drug.getRefillQuantity() == null ? null : joined(drug.getRefillQuantity().toString(), unitName),
                prescriber,
                current(drug),
                drug.isArchived());
    }

    /**
     * Whether the prescription is current. A medication imported from a CDS file is current as
     * its file said ({@link Drug#isCurrent()} reads {@code cdsCurrentness}), as everywhere else in
     * CARLOS: the import archives only historical rows, so a suspended, new or unknown one is not
     * archived. Any other is current while it is not archived and is long-term or not yet expired.
     */
    private static boolean current(Drug drug) {
        if (drug.isArchived()) {
            return false;
        }
        return drug.getCdsCurrentness() == null
                ? Boolean.TRUE.equals(drug.getLongTerm()) || !drug.isExpired()
                : drug.isCurrent();
    }

    /**
     * Item j. The Rx module always stores the user who recorded the prescription as its provider,
     * so an outside prescriber's name, when there is one, is the prescriber's.
     */
    private String prescriberName(Drug drug, Map<String, String> known) {
        String outside = text(drug.getOutsideProviderName());
        if (outside != null) {
            return outside;
        }
        String providerNo = text(drug.getProviderNo());
        return providerNo == null ? null : text(known.computeIfAbsent(providerNo, this::providerName));
    }

    /** "Last, First", or the one part the record holds; empty when the provider is unknown. */
    private String providerName(String providerNo) {
        Provider provider = providerDao.getProvider(providerNo);
        if (provider == null) {
            return "";
        }
        String last = text(provider.getLastName());
        String first = text(provider.getFirstName());
        if (last != null && first != null) {
            return last + ", " + first;
        }
        return last != null ? last : (first != null ? first : "");
    }

    /** Item a: the day the prescription was written, at the clinic. */
    private LocalDate toLocalDate(Date date) {
        if (date instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return date.toInstant().atZone(zone).toLocalDate();
    }

    /**
     * Item e: "1 to 2 TAB" or "1 TAB". A prescription with no numeric dose shows the dose text its
     * CDS file gave, else the directions as written, else nothing.
     */
    private static String dose(Drug drug) {
        float min = drug.getTakeMin();
        float max = drug.getTakeMax();
        boolean validMin = Float.isFinite(min) && min > 0;
        boolean validMax = Float.isFinite(max) && max > 0;
        if (!validMin && !validMax) {
            String imported = text(drug.getCdsDoseText());
            return imported != null
                    ? RxUtil.recordedDoseText(imported, RxUtil.recordedDoseUnit(drug.getUnit(), drug.getDrugForm(),
                            drug.getDosage(), imported))
                    : writtenDirections(drug);
        }
        String amount;
        if (validMin && validMax && max > min) {
            amount = number(min) + " to " + number(max);
        } else {
            amount = number(validMin && validMax ? Math.max(min, max) : (validMin ? min : max));
        }
        return joined(amount, drug.getDrugForm());
    }

    /** The directions on one line, without the drug name and quantity lines stored around them. */
    private static String writtenDirections(Drug drug) {
        return text(RxUtil.renewalDirections(drug).lines().map(String::strip).filter(line -> !line.isEmpty())
                .collect(Collectors.joining("; ")));
    }

    /** Item f: the frequency code, with PRN when the prescription is taken as needed. */
    private static String frequency(Drug drug) {
        String code = text(drug.getFreqCode());
        if (drug.isPrn()) {
            return code == null ? "PRN" : code + " PRN";
        }
        return code;
    }

    /**
     * Combines {@code dosage} and {@code unit} only when {@code dosage} is a bare amount without a
     * unit already attached, preventing doubled units such as {@code "500mg mg"}.
     */
    private static String strength(String dosage, String unit) {
        String amount = text(dosage);
        if (amount == null) {
            return null;
        }
        String unitText = text(unit);
        if (unitText == null) {
            return amount;
        }
        boolean bareAmount = DoseText.numberEnd(amount, 0) == amount.length()
                || BARE_AMOUNT.matcher(amount).matches();
        return bareAmount ? amount + " " + unitText : amount;
    }

    private static String number(float value) {
        if (!Float.isFinite(value)) {
            return Float.toString(value);
        }
        return DoseText.of(value);
    }

    private static String joined(String value, String unit) {
        String first = text(value);
        if (first == null) {
            return null;
        }
        String second = text(unit);
        return second == null ? first : first + " " + second;
    }

    private static String firstText(String... values) {
        for (String value : values) {
            String cleaned = text(value);
            if (cleaned != null) {
                return cleaned;
            }
        }
        return null;
    }

    private static String text(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
