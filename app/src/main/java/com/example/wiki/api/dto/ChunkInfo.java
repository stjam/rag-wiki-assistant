package com.example.wiki.api.dto;

public record ChunkInfo(
        String pageId,
        String title,
        String url,
        String spaceKey,
        int textLength,
        String text
) {}
