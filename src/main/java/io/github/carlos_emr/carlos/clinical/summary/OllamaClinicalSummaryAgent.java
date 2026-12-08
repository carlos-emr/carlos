/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.Set;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.*;

/** Default single-call agent. Model-specific behavior stays out of the host generation service. */
public final class OllamaClinicalSummaryAgent implements ClinicalSummaryAgent {
    // "qwen3.5:35b" is the 35B-A3B mixture-of-experts model, the production model (Ben, 1 Dec 2026): about 24 GB of
    // RAM or a GPU with as much memory. The smaller tags stay for development machines and comparison runs.
    private static final Set<String> MODELS = Set.of("qwen3.5:0.8b", "qwen3.5:2b", "qwen3.5:4b", "qwen3.5:9b",
            "qwen3.5:35b");
    private final int port;
    private final String model;
    private final int timeoutMs;

    public OllamaClinicalSummaryAgent(int port, String model, int timeoutMs) {
        validateConnection(port, timeoutMs);
        if (!MODELS.contains(model)) throw new IllegalArgumentException("Invalid local model configuration");
        this.port = port;
        this.model = model;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public String displayName() { return model + " via local Ollama"; }

    @Override
    public String cacheIdentity() throws IOException {
        verifyLocalModel();
        // Digest identifies weights/template/parameters even when an operator reuses a model tag.
        // Missing metadata disables caching rather than trusting the mutable tag.
        JsonNode tags;
        JsonNode version;
        try {
            tags = get(port, "/api/tags", Math.min(timeoutMs, 3000));
            version = get(port, "/api/version", Math.min(timeoutMs, 3000));
        } catch (IOException unavailable) {
            return null;
        }
        if (tags == null || !tags.path("models").isArray() || version == null
                || !version.path("version").isTextual() || version.path("version").asText().isBlank()) return null;
        for (JsonNode tag : tags.get("models")) {
            if (model.equals(tag.path("name").asText()) && tag.path("digest").isTextual()
                    && tag.path("digest").asText().matches("(?:sha256:)?[a-f0-9]{64}")) {
                return "ollama:" + port + ":" + model + ":" + tag.get("digest").asText()
                        + ":" + version.get("version").asText() + ":no-think:temp0:ctx16384:predict4096";
            }
        }
        return null;
    }

    private void verifyLocalModel() throws IOException {
        JsonNode info = post(port, "/api/show", JSON.writeValueAsBytes(JSON.createObjectNode().put("model", model)),
                Math.min(timeoutMs, 3000));
        if (info == null || !info.isObject() || !info.path("remote_model").asText("").isBlank()
                || !info.path("remote_host").asText("").isBlank()) {
            throw new IOException("Cloud-backed Ollama models are not permitted");
        }
    }

    @Override
    public JsonNode generate(JsonNode request) throws IOException {
        ObjectNode bundle = JSON.createObjectNode();
        bundle.set("sources", request.get("sources").deepCopy());
        ObjectNode payload = JSON.createObjectNode().put("model", model)
                .put("system", request.get("instructions").asText())
                .put("prompt", JSON.writeValueAsString(bundle)).put("stream", false).put("think", false)
                .put("keep_alive", "5m");
        ObjectNode schema = providerWireSchema(request);
        JsonNode properties = schema.path("properties");
        if (properties.has("coverage") && properties.has("claims")) {
            ObjectNode coverage = (ObjectNode) properties.path("coverage");
            // The clinical model reviews only sources it did not cite; the host records cited ones.
            coverage.put("minItems", 0).put("maxItems", request.get("sources").size());
            var coverageIds = ((ObjectNode) coverage.path("items").path("properties").path("source_id")).putArray("enum");
            ObjectNode citations = (ObjectNode) properties.path("claims").path("items").path("properties").path("source_ids");
            citations.put("maxItems", request.get("sources").size());
            var citationIds = ((ObjectNode) citations.path("items")).putArray("enum");
            request.get("sources").forEach(source -> {
                coverageIds.add(source.get("id").asText());
                citationIds.add(source.get("id").asText());
            });
        }
        payload.set("format", schema);
        payload.putObject("options").put("temperature", 0).put("num_ctx", 16384).put("num_predict", 4096);
        byte[] body = JSON.writeValueAsBytes(payload);
        if (body.length > MAX_REQUEST_BYTES) throw new IllegalArgumentException("Ollama context limit exceeded");
        verifyLocalModel();
        JsonNode response = post(port, "/api/generate", body, timeoutMs);
        if (response != null && model.equals(response.path("model").asText())
                && response.path("done").asBoolean() && "length".equals(response.path("done_reason").asText())) {
            throw new ClinicalSummaryOutputLimitException();
        }
        if (response == null || !response.isObject() || !response.path("done").isBoolean()
                || !response.path("done").booleanValue() || !"stop".equals(response.path("done_reason").asText())
                || !model.equals(response.path("model").asText()) || !response.path("response").isTextual()) {
            throw new IOException("Incomplete Ollama response");
        }
        return JSON.readTree(response.get("response").asText());
    }

    @Override
    public JsonNode repair(JsonNode request) throws IOException {
        ObjectNode bundle = JSON.createObjectNode();
        bundle.set("statements", request.get("statements").deepCopy());
        bundle.set("sources", request.get("sources").deepCopy());
        ObjectNode schema = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        schema.putArray("required").add("statements");
        ObjectNode item = schema.putObject("properties").putObject("statements").put("type", "array").putObject("items")
                .put("type", "object").put("additionalProperties", false);
        item.putArray("required").add("id").add("text");
        ArrayNode ids = item.putObject("properties").putObject("id").put("type", "string").putArray("enum");
        request.get("statements").forEach(statement -> ids.add(statement.get("id").asText()));
        ((ObjectNode) item.get("properties")).putObject("text").put("type", "string").put("minLength", 1);
        ObjectNode payload = JSON.createObjectNode().put("model", model)
                .put("system", request.get("instructions").asText())
                .put("prompt", JSON.writeValueAsString(bundle)).put("stream", false).put("think", false)
                .put("keep_alive", "5m");
        payload.set("format", schema);
        payload.putObject("options").put("temperature", 0).put("num_ctx", 16384).put("num_predict", 2048);
        byte[] body = JSON.writeValueAsBytes(payload);
        if (body.length > MAX_REQUEST_BYTES) return null;
        verifyLocalModel();
        JsonNode response = post(port, "/api/generate", body, timeoutMs);
        if (response == null || !"stop".equals(response.path("done_reason").asText())
                || !model.equals(response.path("model").asText()) || !response.path("response").isTextual()) {
            throw new IOException("Incomplete Ollama repair response");
        }
        return JSON.readTree(response.get("response").asText());
    }
}
