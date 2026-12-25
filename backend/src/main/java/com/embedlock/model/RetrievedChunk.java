package com.embedlock.model;

import java.util.UUID;

public record RetrievedChunk(
        UUID documentId,
        String title,
        int chunkIndex,
        String content,
        double score) {}
