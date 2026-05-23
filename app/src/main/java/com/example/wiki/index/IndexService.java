package com.example.wiki.index;

import com.example.wiki.config.AppProperties;
import com.example.wiki.model.WikiPage;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class IndexService {

    private static final Logger log = LoggerFactory.getLogger(IndexService.class);

    private final EmbeddingModel embeddingModel;
    private final AppProperties props;

    private final AtomicReference<InMemoryEmbeddingStore<TextSegment>> storeRef;
    private final AtomicInteger chunkCount = new AtomicInteger(0);

    public IndexService(EmbeddingModel embeddingModel,
                        InMemoryEmbeddingStore<TextSegment> initialStore,
                        AppProperties props) {
        this.embeddingModel = embeddingModel;
        this.props = props;
        this.storeRef = new AtomicReference<>(initialStore);
    }

    public InMemoryEmbeddingStore<TextSegment> getStore() {
        return storeRef.get();
    }

    public int getChunkCount() {
        return chunkCount.get();
    }

    public IndexResult indexPages(List<WikiPage> pages) {
        InMemoryEmbeddingStore<TextSegment> newStore = new InMemoryEmbeddingStore<>();
        int indexed = 0;
        int totalChunks = 0;
        List<String> errors = new ArrayList<>();
        int chunkSize = props.getIndex().getChunkSize();
        int chunkOverlap = props.getIndex().getChunkOverlap();

        var splitter = DocumentSplitters.recursive(chunkSize, chunkOverlap);

        for (WikiPage page : pages) {
            try {
                Document doc = Document.from(page.content(), buildMetadata(page));
                List<TextSegment> segments = splitter.split(doc);

                List<TextSegment> segmentsWithMeta = new ArrayList<>();
                for (TextSegment seg : segments) {
                    segmentsWithMeta.add(TextSegment.from(seg.text(), buildMetadata(page)));
                }

                var embeddings = embeddingModel.embedAll(segmentsWithMeta).content();
                for (int i = 0; i < embeddings.size(); i++) {
                    newStore.add(embeddings.get(i), segmentsWithMeta.get(i));
                }

                totalChunks += segmentsWithMeta.size();
                indexed++;
                log.debug("Проиндексирована страница '{}': {} чанков", page.title(), segmentsWithMeta.size());
            } catch (Exception e) {
                String reason = "Ошибка индексации '" + page.title() + "': " + e.getMessage();
                errors.add(reason);
                log.warn(reason);
            }
        }

        storeRef.set(newStore);
        chunkCount.set(totalChunks);
        log.info("Индексация завершена: {} страниц, {} чанков, {} ошибок", indexed, totalChunks, errors.size());
        return new IndexResult(indexed, errors);
    }

    private Metadata buildMetadata(WikiPage page) {
        return new Metadata()
                .put("pageId", page.id())
                .put("title", page.title())
                .put("url", page.url())
                .put("spaceKey", page.spaceKey())
                .put("lastModified", page.lastModified().toString());
    }

    public record IndexResult(int indexed, List<String> errors) {}
}
