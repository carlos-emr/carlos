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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrBundlePage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrGatewayExchange;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionRecord;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrLogRedaction;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/**
 * Writes one row of the DHDR transaction log (DHDR15.01, OAG04.02) in a transaction of its own,
 * so the row is committed before the next gateway call starts and survives whatever happens to
 * the request afterwards.
 *
 * <p>The row holds no patient name, health card number, date of birth, query string, FHIR body
 * or token. Text that came from outside CARLOS is prepared here, because the table cannot do it:
 * returned messages lose every run of six or more digits and all control characters, and every
 * value is cut to its column, which production MariaDB would otherwise do silently and strict
 * mode would answer by refusing the whole row.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrTransactionLogPersister {

    /** Start of a support reference CARLOS makes for a search that never reached the gateway client. */
    static final String SUPPORT_REF_PREFIX = "DHDR-";

    /** The longest description kept from one issue. */
    static final int MAX_ISSUE_DESCRIPTION = 500;

    /** The most characters of issues kept in one row; the column is a TEXT of 65,535 bytes. */
    static final int MAX_ISSUES_CHARACTERS = 15_000;

    /** The most characters of identifiers kept in one list of one row. */
    static final int MAX_IDENTIFIER_LIST_CHARACTERS = 1_000_000;

    /** The longest single identifier kept in a list. */
    static final int MAX_LISTED_IDENTIFIER = 255;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final ObjectMapper JSON = new ObjectMapper();

    private final DhdrTransactionLogDao transactionLogDao;

    /**
     * The row that was written.
     *
     * @param transactionId Long the row's id
     * @param supportRef    String the support reference stored on it
     */
    public record Receipt(Long transactionId, String supportRef) {
    }

    /**
     * @param transactionLogDao DhdrTransactionLogDao the log's DAO
     */
    public DhdrTransactionLogPersister(DhdrTransactionLogDao transactionLogDao) {
        this.transactionLogDao = Objects.requireNonNull(transactionLogDao, "transactionLogDao");
    }

    /**
     * @param record DhdrTransactionRecord what to record
     * @return Receipt the id of the new row and its support reference: the gateway call's own,
     *         or one made here when no call was made
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Receipt record(DhdrTransactionRecord record) {
        Objects.requireNonNull(record, "record");
        DhdrGatewayExchange exchange = record.exchange();
        DhdrBundlePage page = record.page();

        DhdrTransactionLog row = new DhdrTransactionLog();
        row.setStartedAt(record.startedAt());
        row.setCompletedAt(record.completedAt());
        row.setEhrService(orDefault(DhdrLogRedaction.identifier(record.ehrService(), 64),
                DhdrConfig.DEFAULT_SERVICE_LABEL));
        row.setTransactionType(DhdrLogRedaction.identifier(record.transactionType(), 32));
        row.setProviderNo(record.providerNo());
        row.setDemographicNo(record.demographicNo());
        row.setUao(DhdrLogRedaction.identifier(record.uao(), 128));
        row.setGatewayClientId(DhdrLogRedaction.identifier(record.gatewayClientId(), 255));
        row.setStatus(record.outcome().status().name());
        row.setOutcome(record.outcome().name());
        row.setEmrMessage(DhdrLogRedaction.message(record.emrMessage(), 512));
        if (record.period() != null) {
            row.setSearchMode(record.period().mode().name());
        }
        row.setSearchFrom(record.from());
        row.setSearchTo(record.to());

        String supportRef = null;
        if (exchange != null) {
            row.setEmrTransactionId(DhdrLogRedaction.identifier(exchange.requestIdSent(), 64));
            row.setGatewayTransactionId(DhdrLogRedaction.identifier(exchange.requestIdReturned(), 128));
            row.setCorrelationId(DhdrLogRedaction.identifier(exchange.correlationId(), 128));
            row.setEhrTransactionId(DhdrLogRedaction.identifier(exchange.lobTransactionId(), 128));
            row.setHttpStatus(exchange.httpStatus());
            supportRef = DhdrLogRedaction.identifier(exchange.supportRef(), 64);
        }
        if (supportRef == null) {
            supportRef = newSupportRef();
        }
        row.setSupportRef(supportRef);

        if (page != null && page.readable()) {
            row.setIssues(issuesJson(page.issues()));
            row.setResultCount(page.events().size());
            row.setBundleId(DhdrLogRedaction.identifier(page.bundleId(), 128));
            row.setDocumentIds(identifierList(page.documentIds()));
            row.setDispenseRefs(identifierList(page.dispenseRefs()));
        }
        row.setLastUpdateUser(record.providerNo());
        row.setLastUpdateDate(record.completedAt() == null ? record.startedAt() : record.completedAt());

        transactionLogDao.persist(row);
        return new Receipt(row.getId(), supportRef);
    }

    /**
     * Every returned issue as a JSON array of objects with {@code severity}, {@code code},
     * {@code detailCode} and {@code description}; the description redacted. Issues past the
     * size kept are counted in a last object, {@code {"omitted": n}}, so none is dropped unseen.
     */
    static String issuesJson(List<DhdrOutcomeIssue> issues) {
        if (issues == null || issues.isEmpty()) {
            return null;
        }
        ArrayNode array = JSON.createArrayNode();
        int length = 2;
        int omitted = 0;
        for (DhdrOutcomeIssue issue : issues) {
            ObjectNode node = JSON.createObjectNode();
            put(node, "severity", DhdrLogRedaction.identifier(issue.severity(), 32));
            put(node, "code", DhdrLogRedaction.identifier(issue.code(), 64));
            put(node, "detailCode", DhdrLogRedaction.identifier(issue.detailCode(), 64));
            put(node, "description", DhdrLogRedaction.message(issue.description(), MAX_ISSUE_DESCRIPTION));
            int nodeLength = write(node).length() + 1;
            if (omitted > 0 || length + nodeLength > MAX_ISSUES_CHARACTERS) {
                omitted++;
                continue;
            }
            array.add(node);
            length += nodeLength;
        }
        if (omitted > 0) {
            array.add(JSON.createObjectNode().put("omitted", omitted));
        }
        return write(array);
    }

    /**
     * The identifiers of one page, one to a line. An identifier is a resource id or an entry
     * address, so nothing is removed from it; it is only cut to a line's length. Identifiers
     * past the size kept are counted on a last line.
     */
    static String identifierList(List<String> identifiers) {
        if (identifiers == null || identifiers.isEmpty()) {
            return null;
        }
        StringBuilder list = new StringBuilder();
        int omitted = 0;
        for (String identifier : identifiers) {
            String line = DhdrLogRedaction.identifier(identifier, MAX_LISTED_IDENTIFIER);
            if (line == null) {
                continue;
            }
            if (omitted > 0 || list.length() + line.length() + 1 > MAX_IDENTIFIER_LIST_CHARACTERS) {
                omitted++;
                continue;
            }
            if (list.length() > 0) {
                list.append('\n');
            }
            list.append(line);
        }
        if (omitted > 0) {
            list.append('\n').append("(+").append(omitted).append(" more)");
        }
        return list.length() == 0 ? null : list.toString();
    }

    /**
     * @return String a new support reference for a search that never reached the gateway client
     */
    static String newSupportRef() {
        byte[] random = new byte[9];
        SECURE_RANDOM.nextBytes(random);
        return SUPPORT_REF_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static void put(ObjectNode node, String name, String value) {
        if (value != null) {
            node.put(name, value);
        }
    }

    private static String write(Object node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("could not serialise DHDR issues", impossible);
        }
    }

    private static String orDefault(String value, String fallback) {
        return value == null ? fallback : value;
    }
}
