package com.example.wiki.model;

import java.util.List;

public record ImportReport(
        int received,
        int indexed,
        int skipped,
        List<String> skipReasons
) {}
