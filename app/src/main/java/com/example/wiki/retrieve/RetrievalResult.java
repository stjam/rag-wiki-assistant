package com.example.wiki.retrieve;

import com.example.wiki.model.Source;
import dev.langchain4j.data.segment.TextSegment;

import java.util.List;

public record RetrievalResult(List<TextSegment> chunks, List<Source> sources) {}
