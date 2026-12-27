package com.embedlock.documents;

import com.embedlock.model.ModelClient;
import com.embedlock.security.AuthenticatedUser;
import com.embedlock.security.WorkspaceRole;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class DocumentService {
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private final Chunker chunker;
    private final ModelClient modelClient;
    private final DocumentStorage storage;

    public DocumentService(Chunker chunker, ModelClient modelClient, DocumentStorage storage) {
        this.chunker = chunker;
        this.modelClient = modelClient;
        this.storage = storage;
    }

    public DocumentStorage.DocumentView upload(
            AuthenticatedUser user,
            MultipartFile file,
            String requestedRoles) {
        if (file.isEmpty() || file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a non-empty file under 5 MiB.");
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null
                || !(originalFilename.toLowerCase().endsWith(".txt") || originalFilename.toLowerCase().endsWith(".md"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only .txt and .md files are supported.");
        }
        List<WorkspaceRole> roles = parseRoles(requestedRoles);
        String content;
        try {
            content = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file could not be read.", exception);
        }
        List<String> chunks = chunker.split(content);
        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The document has no readable text.");
        }
        List<List<Float>> embeddings = modelClient.embed(chunks);
        if (embeddings.size() != chunks.size()) {
            throw new IllegalStateException("The embedding provider returned an incomplete document embedding.");
        }
        String title = originalFilename.replaceAll("[\\r\\n\\t]", " ").trim();
        return storage.insert(user, title, roles, chunks, embeddings);
    }

    public List<DocumentStorage.DocumentView> list(AuthenticatedUser user) {
        return storage.list(user);
    }

    public void delete(AuthenticatedUser user, UUID documentId) {
        storage.delete(user, documentId);
    }

    private List<WorkspaceRole> parseRoles(String input) {
        try {
            List<WorkspaceRole> roles = Arrays.stream(input.split(","))
                    .map(String::trim)
                    .filter(value -> !value.isEmpty())
                    .map(value -> WorkspaceRole.valueOf(value.toUpperCase()))
                    .distinct()
                    .toList();
            if (roles.isEmpty()) {
                throw new IllegalArgumentException("At least one role is required.");
            }
            return roles;
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Allowed roles must be a comma-separated list of ADMIN, EDITOR, and READER.",
                    exception);
        }
    }
}
