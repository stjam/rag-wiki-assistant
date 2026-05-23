package com.example.wiki.api.dto;

import com.example.wiki.model.Source;

import java.util.List;

public record ChatResponse(String answer, List<Source> sources) {}
