package com.example.wiki.api.dto;

public record ChunkSearchResult(
        String title,
        String url,
        String spaceKey,
        double score,
        String text
) {}
