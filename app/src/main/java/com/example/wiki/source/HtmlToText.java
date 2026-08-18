package com.example.wiki.source;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;

import java.util.List;

/**
 * Конвертирует HTML в текст, сохраняя структуру (заголовки, списки, таблицы, код),
 * вместо того чтобы схлопывать всё в один абзац как Jsoup.text()/Jsoup.clean(Safelist.none()).
 * Для чанкинга и генерации ответа разница ощутима: сплиттер режет по границам абзацев/строк,
 * а не посреди таблицы, и модель видит, что было списком, а что — блоком кода.
 */
public final class HtmlToText {

    private HtmlToText() {}

    /** Обычный HTML (например, отрендеренный экспорт Confluence с id="main-content"). */
    public static String fromHtml(String html) {
        if (html == null || html.isBlank()) return "";
        Document doc = Jsoup.parse(html);
        StringBuilder sb = new StringBuilder();
        renderChildren(doc.body() != null ? doc.body() : doc, sb);
        return collapse(sb.toString());
    }

    /** "Storage format" Confluence REST API — XHTML с ac:/ri: макросами и CDATA-блоками кода. */
    public static String fromConfluenceStorage(String storageXhtml) {
        if (storageXhtml == null || storageXhtml.isBlank()) return "";
        Document doc = Jsoup.parse(storageXhtml, "", Parser.xmlParser());
        StringBuilder sb = new StringBuilder();
        renderChildren(doc, sb);
        return collapse(sb.toString());
    }

    private static void renderChildren(Element parent, StringBuilder sb) {
        for (Node child : parent.childNodes()) {
            render(child, sb);
        }
    }

    private static void render(Node node, StringBuilder sb) {
        if (node instanceof TextNode textNode) {
            String text = textNode.text();
            if (!text.isBlank()) {
                sb.append(text);
            }
            return;
        }
        if (!(node instanceof Element el)) {
            return;
        }

        String tag = el.tagName().toLowerCase();

        // Confluence: <ac:structured-macro ac:name="code"><ac:plain-text-body><![CDATA[...]]>
        if (tag.equals("ac:structured-macro") && "code".equalsIgnoreCase(el.attr("ac:name"))) {
            List<Element> body = el.getElementsByTag("ac:plain-text-body");
            String code = body.isEmpty() ? el.text() : body.get(0).text();
            sb.append("\n```\n").append(code).append("\n```\n\n");
            return;
        }
        // Прочие confluence-макросы (info/warning/panel/expand/...) — просто их видимый текст.
        if (tag.startsWith("ac:") || tag.startsWith("ri:")) {
            String text = el.text();
            if (!text.isBlank()) {
                sb.append(text).append("\n\n");
            }
            return;
        }

        switch (tag) {
            case "h1", "h2", "h3", "h4", "h5", "h6" -> {
                int level = Character.getNumericValue(tag.charAt(1));
                sb.append("\n").append("#".repeat(level)).append(" ").append(el.text().trim()).append("\n\n");
            }
            case "br" -> sb.append("\n");
            case "p", "div" -> {
                renderChildren(el, sb);
                sb.append("\n\n");
            }
            case "ul", "ol" -> {
                renderList(el, sb, tag.equals("ol"));
                sb.append("\n");
            }
            case "table" -> {
                renderTable(el, sb);
                sb.append("\n");
            }
            case "pre" -> sb.append("\n```\n").append(el.text()).append("\n```\n\n");
            case "code" -> sb.append("`").append(el.text()).append("`");
            case "blockquote" -> sb.append("> ").append(el.text().trim()).append("\n\n");
            case "a" -> {
                String href = el.attr("href");
                String text = el.text();
                if (href.isBlank()) {
                    sb.append(text);
                } else {
                    sb.append("[").append(text).append("](").append(href).append(")");
                }
            }
            case "strong", "b" -> sb.append("**").append(el.text()).append("**");
            case "em", "i" -> sb.append("_").append(el.text()).append("_");
            default -> renderChildren(el, sb);
        }
    }

    private static void renderList(Element listEl, StringBuilder sb, boolean ordered) {
        int i = 1;
        for (Element li : listEl.children()) {
            if (!li.tagName().equalsIgnoreCase("li")) continue;
            StringBuilder itemSb = new StringBuilder();
            renderChildren(li, itemSb);
            String itemText = itemSb.toString().trim().replace("\n", " ");
            if (itemText.isBlank()) continue;
            sb.append(ordered ? (i++ + ". ") : "- ").append(itemText).append("\n");
        }
    }

    private static void renderTable(Element table, StringBuilder sb) {
        List<Element> rows = table.select("tr");
        boolean headerRuleWritten = false;
        for (Element row : rows) {
            List<Element> cells = row.select("> th, > td");
            if (cells.isEmpty()) continue;
            StringBuilder line = new StringBuilder("|");
            for (Element cell : cells) {
                line.append(" ").append(cell.text().trim().replace("|", "\\|")).append(" |");
            }
            sb.append(line).append("\n");
            if (!headerRuleWritten) {
                sb.append("|").append(" --- |".repeat(cells.size())).append("\n");
                headerRuleWritten = true;
            }
        }
    }

    private static String collapse(String text) {
        return text.replaceAll("\n{3,}", "\n\n").trim();
    }
}
