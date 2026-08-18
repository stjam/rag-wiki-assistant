package com.example.wiki.api.dto;

import java.util.List;

public record SourceConfig(
        String baseUrl,
        String authType,
        String credential,
        List<String> spaceKeys,
        String serverType
) {}
