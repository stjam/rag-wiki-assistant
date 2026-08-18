package com.example.wiki.source;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HtmlToTextTest {

    @Test
    void convertsHeadingsListsAndParagraphs() {
        String html = """
                <h1>Title</h1>
                <p>Intro paragraph.</p>
                <h2>Section</h2>
                <ul><li>first</li><li>second</li></ul>
                """;

        String text = HtmlToText.fromHtml(html);

        assertThat(text).contains("# Title", "## Section", "Intro paragraph.", "- first", "- second");
    }

    @Test
    void convertsTableToMarkdown() {
        String html = "<table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr></table>";

        String text = HtmlToText.fromHtml(html);

        assertThat(text).contains("| A | B |", "| --- | --- |", "| 1 | 2 |");
    }

    @Test
    void convertsPreBlockToFencedCode() {
        String html = "<pre>kcat -C -b broker:9091 -t topic</pre>";

        String text = HtmlToText.fromHtml(html);

        assertThat(text).contains("```\nkcat -C -b broker:9091 -t topic\n```");
    }

    @Test
    void convertsLinksToMarkdown() {
        String html = "<p>See <a href=\"https://wiki/dev\">dev docs</a>.</p>";

        String text = HtmlToText.fromHtml(html);

        assertThat(text).contains("[dev docs](https://wiki/dev)");
    }

    @Test
    void confluenceCodeMacroBecomesFencedCodeBlock() {
        // Реальный формат Confluence storage: <ac:structured-macro ac:name="code"><ac:plain-text-body><![CDATA[...]]>
        String storage = """
                <p>Команда:</p>
                <ac:structured-macro ac:name="code">
                  <ac:plain-text-body><![CDATA[kcat -C -b broker:9091 -t topic]]></ac:plain-text-body>
                </ac:structured-macro>
                """;

        String text = HtmlToText.fromConfluenceStorage(storage);

        assertThat(text).contains("Команда:", "```\nkcat -C -b broker:9091 -t topic\n```");
    }

    @Test
    void unknownConfluenceMacroFallsBackToVisibleText() {
        String storage = "<ac:structured-macro ac:name=\"info\"><ac:rich-text-body><p>Важно: читай доку</p></ac:rich-text-body></ac:structured-macro>";

        String text = HtmlToText.fromConfluenceStorage(storage);

        assertThat(text).contains("Важно: читай доку");
    }

    @Test
    void blankInputProducesEmptyString() {
        assertThat(HtmlToText.fromHtml(null)).isEmpty();
        assertThat(HtmlToText.fromHtml("")).isEmpty();
        assertThat(HtmlToText.fromConfluenceStorage(" ")).isEmpty();
    }
}
