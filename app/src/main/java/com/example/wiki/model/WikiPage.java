package com.example.wiki.model;

import java.time.Instant;

public record WikiPage(
        String id,
        String title,
        String spaceKey,
        String url,
        Instant lastModified,
        String content
) {}
