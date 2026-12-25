package com.embedlock.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class OpenAiCompatibleModelClient implements ModelClient {
    private static final int EMBEDDING_DIMENSIONS = 1536;
    private static final int EMBEDDING_BATCH_SIZE = 32;

    private final RestClient client;
    private final String apiKey;
    private final String embeddingModel;
    private final String chatModel;

    public OpenAiCompatibleModelClient(
            RestClient.Builder builder,
            @Value("${embedlock.model.base-url}") String baseUrl,
            @Value("${embedlock.model.api-key}") String apiKey,
            @Value("${embedlock.model.embedding-model}") String embeddingModel,
            @Value("${embedlock.model.chat-model}") String chatModel) {
        this.client = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
    }

    @Override
    public List<List<Float>> embed(List<String> input) {
        requireApiKey();
        List<List<Float>> result = new ArrayList<>(input.size());
        for (int start = 0; start < input.size(); start += EMBEDDING_BATCH_SIZE) {
            List<String> batch = input.subList(start, Math.min(start + EMBEDDING_BATCH_SIZE, input.size()));
            EmbeddingResponse response = post(
                    "/embeddings",
                    new EmbeddingRequest(embeddingModel, batch),
                    EmbeddingResponse.class);
            if (response == null || response.data() == null) {
                throw new ModelProviderException("The embedding provider returned an invalid response.");
            }
            List<EmbeddingDatum> data = response.data().stream()
                    .sorted(Comparator.comparingInt(EmbeddingDatum::index))
                    .toList();
            if (data.size() != batch.size()) {
                throw new ModelProviderException("The embedding provider returned an incomplete response.");
            }
            for (EmbeddingDatum datum : data) {
                if (datum.embedding().size() != EMBEDDING_DIMENSIONS) {
                    throw new ModelProviderException("The embedding provider returned an unsupported vector size.");
                }
                result.add(datum.embedding());
            }
        }
        return result;
    }

    @Override
    public String answer(String question, List<RetrievedChunk> sources) {
        requireApiKey();
        String context = sources.stream()
                .map(source -> "[%s] %s (chunk %d)\n%s".formatted(
                        source.documentId(), source.title(), source.chunkIndex(), source.content()))
                .reduce((first, second) -> first + "\n\n" + second)
                .orElse("");
        var request = new ChatRequest(
                chatModel,
                List.of(
                        new ChatMessage("system", """
                                Answer only from the provided document excerpts. If they do not contain the answer,
                                say you do not have enough information. Cite supporting excerpts with their exact
                                [document UUID] marker. Do not invent citations or facts.
                                """),
                        new ChatMessage("user", "Question:\n" + question + "\n\nAuthorized document excerpts:\n" + context)),
                0.1);
        ChatResponse response = post("/chat/completions", request, ChatResponse.class);
        if (response == null
                || response.choices() == null
                || response.choices().isEmpty()
                || response.choices().get(0).message() == null
                || response.choices().get(0).message().content() == null) {
            throw new ModelProviderException("The chat provider returned an empty answer.");
        }
        return response.choices().get(0).message().content().trim();
    }

    private <T> T post(String path, Object body, Class<T> responseType) {
        try {
            return client.post()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .body(body)
                    .retrieve()
                    .body(responseType);
        } catch (RestClientException exception) {
            throw new ModelProviderException("The configured model provider request failed.", exception);
        }
    }

    private void requireApiKey() {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ModelProviderException("Configure OPENAI_API_KEY before uploading documents or asking questions.");
        }
    }

    private record EmbeddingRequest(String model, List<String> input) {}
    private record EmbeddingResponse(List<EmbeddingDatum> data) {}
    private record EmbeddingDatum(List<Float> embedding, int index) {}
    private record ChatRequest(String model, List<ChatMessage> messages, double temperature) {}
    private record ChatMessage(String role, String content) {}
    private record ChatResponse(List<ChatChoice> choices) {}
    private record ChatChoice(ChatMessage message) {}
}
