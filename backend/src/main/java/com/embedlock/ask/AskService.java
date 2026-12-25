package com.embedlock.ask;

import com.embedlock.audit.AuditService;
import com.embedlock.documents.DocumentStorage;
import com.embedlock.model.ModelClient;
import com.embedlock.model.ModelProviderException;
import com.embedlock.model.RetrievedChunk;
import com.embedlock.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AskService {
    private static final int MAX_SOURCES = 6;

    private final ModelClient modelClient;
    private final DocumentStorage documentStorage;
    private final AuditService auditService;

    public AskService(ModelClient modelClient, DocumentStorage documentStorage, AuditService auditService) {
        this.modelClient = modelClient;
        this.documentStorage = documentStorage;
        this.auditService = auditService;
    }

    public AskResponse ask(AuthenticatedUser user, String question) {
        UUID auditId = auditService.begin(user, question);
        try {
            List<Float> queryEmbedding = modelClient.embed(List.of(question)).get(0);
            List<RetrievedChunk> sources = documentStorage.search(user, queryEmbedding, MAX_SOURCES);
            String answer = sources.isEmpty()
                    ? "I couldn't find any documents you can access that match that question."
                    : modelClient.answer(question, sources);
            List<UUID> documentIds = sources.stream()
                    .map(RetrievedChunk::documentId)
                    .distinct()
                    .toList();
            auditService.complete(user, auditId, documentIds);
            return new AskResponse(auditId, answer, sources);
        } catch (RuntimeException exception) {
            String errorCode = exception instanceof ModelProviderException
                    ? "MODEL_PROVIDER_UNAVAILABLE"
                    : "REQUEST_FAILED";
            try {
                auditService.fail(user, auditId, errorCode);
            } catch (RuntimeException auditException) {
                exception.addSuppressed(auditException);
            }
            throw exception;
        }
    }

    public record AskResponse(UUID auditId, String answer, List<RetrievedChunk> sources) {}
}
