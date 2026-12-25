package com.embedlock.model;

import java.util.List;

public interface ModelClient {
    List<List<Float>> embed(List<String> input);

    String answer(String question, List<RetrievedChunk> sources);
}
