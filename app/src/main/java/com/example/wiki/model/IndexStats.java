package com.example.wiki.model;

public record IndexStats(
        int pageCount,
        int chunkCount,
        String activeSource,
        String status,
        ImportReport lastImportReport
) {}
