package com.example.wiki.source;

import com.example.wiki.model.WikiPage;

import java.util.List;

public interface DocumentSource {
    List<WikiPage> load();
    String name();
}
