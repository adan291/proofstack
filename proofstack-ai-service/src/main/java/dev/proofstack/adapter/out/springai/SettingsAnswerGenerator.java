package dev.proofstack.adapter.out.springai;

import dev.proofstack.adapter.out.llm.LlmClient;
import dev.proofstack.core.domain.content.ContentGenerationException;
import dev.proofstack.core.domain.content.ContentGenerationException.Kind;
import dev.proofstack.core.domain.knowledge.DraftAnswer;
import dev.proofstack.core.domain.knowledge.KnowledgeChunk;
import dev.proofstack.core.port.out.AnswerGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Driven adapter: answers with any provider the text assistant can talk to (OpenAI-compatible, Anthropic,
 * Gemini, Ollama), configured through the same settings as Studio and {@code generate}.
 *
 * <p>It reuses the prompt, the source fencing and the language handling of {@link ChatModelAnswerGenerator}, so
 * both generators behave the same and the prompt lives in one place.
 */
public final class SettingsAnswerGenerator implements AnswerGenerator {

    private static final String SCHEMA = "{\"type\":\"object\",\"additionalProperties\":false,"
            + "\"required\":[\"answerable\",\"answer\",\"citations\"],\"properties\":{"
            + "\"answerable\":{\"type\":\"boolean\"},\"answer\":{\"type\":\"string\"},"
            + "\"citations\":{\"type\":\"array\",\"items\":{\"type\":\"string\"}}}}";

    private final LlmClient client;
    private final ObjectMapper json;
    private final JsonNode schema;
    private final String systemTemplate;

    public SettingsAnswerGenerator(LlmClient client, ObjectMapper json) {
        this.client = Objects.requireNonNull(client, "client");
        this.json = Objects.requireNonNull(json, "json");
        this.schema = json.readTree(SCHEMA);
        this.systemTemplate = ChatModelAnswerGenerator.promptTemplate();
    }

    @Override
    public DraftAnswer answer(String question, String language, List<KnowledgeChunk> context) {
        String system = systemTemplate.replace("{{language}}", ChatModelAnswerGenerator.languageName(language))
                + "\n\nRespond with a single JSON object with the fields answerable (boolean), answer (string) "
                + "and citations (array of source ids). No text outside the JSON.";
        String user = "<portfolio-data>\n" + ChatModelAnswerGenerator.sources(context) + "</portfolio-data>\n\nQuestion: "
                + ChatModelAnswerGenerator.neutralize(question);
        String raw = client.completeJson(system, user, schema);
        if (raw == null || raw.isBlank()) {
            throw new ContentGenerationException("chat model returned an empty answer", Kind.INVALID_OUTPUT);
        }
        try {
            JsonNode node = json.readTree(raw);
            if (!node.path("answerable").isBoolean() || !node.path("answer").isString()) {
                throw new ContentGenerationException("chat model answer does not match the contract", Kind.INVALID_OUTPUT);
            }
            List<String> citations = new ArrayList<>();
            node.path("citations").forEach(c -> citations.add(c.asString()));
            return new DraftAnswer(node.get("answerable").asBoolean(), node.get("answer").asString(), citations);
        } catch (ContentGenerationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ContentGenerationException("chat model answer is not valid JSON for the contract",
                    Kind.INVALID_OUTPUT, e);
        }
    }
}
