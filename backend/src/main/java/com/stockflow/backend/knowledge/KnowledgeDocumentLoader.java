package com.stockflow.backend.knowledge;

import org.springframework.ai.document.Document;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class KnowledgeDocumentLoader {
    private static final Pattern SECTION = Pattern.compile("(?m)^## (KB-[A-Z]+-\\d+)：(.+)$");
    private static final int MAX_SECTION_LENGTH = 6000;

    public Corpus load(String model, int dimensions) throws IOException {
        return load(new PathMatchingResourcePatternResolver().getResources("classpath*:knowledge/*.md"), model, dimensions);
    }

    Corpus load(Resource[] resources, String model, int dimensions) throws IOException {
        var documents = new ArrayList<Document>();
        var rules = new HashSet<String>();
        Arrays.sort(resources, Comparator.comparing(resource -> Objects.requireNonNull(resource.getFilename())));
        for (Resource resource : resources) {
            String text = resource.getContentAsString(StandardCharsets.UTF_8).replace("\r\n", "\n");
            if (!text.startsWith("---\n")) continue;
            int end = text.indexOf("\n---\n", 4);
            if (end < 0) throw new IOException("Invalid knowledge metadata");
            String metadata = text.substring(4, end);
            if (!"true".equals(field(metadata, "rag_ingest"))) continue;
            String title = field(metadata, "title");
            String updatedAt = field(metadata, "updated_at");
            String body = text.substring(end + 5);
            var matcher = SECTION.matcher(body);
            var starts = new ArrayList<Integer>();
            var ids = new ArrayList<String>();
            var headings = new ArrayList<String>();
            while (matcher.find()) {
                starts.add(matcher.start()); ids.add(matcher.group(1)); headings.add(matcher.group(2));
            }
            for (int i = 0; i < starts.size(); i++) {
                if (!rules.add(ids.get(i))) throw new IOException("Duplicate knowledge rule: " + ids.get(i));
                String section = body.substring(starts.get(i), i + 1 < starts.size() ? starts.get(i + 1) : body.length()).trim();
                // Preserve each rule and its caveats; reject rather than silently truncate.
                if (section.length() > MAX_SECTION_LENGTH) throw new IOException("Knowledge section too long: " + ids.get(i));
                String content = title + "\n" + section;
                var fields = new HashMap<String, Object>();
                fields.put("source", Objects.requireNonNull(resource.getFilename()));
                fields.put("ruleId", ids.get(i)); fields.put("heading", headings.get(i));
                fields.put("updatedAt", updatedAt); fields.put("model", model);
                fields.put("scope", "stockflow-business");
                String id = UUID.nameUUIDFromBytes((model + "\n" + dimensions + "\n" + resource.getFilename()
                        + "\n" + content).getBytes(StandardCharsets.UTF_8)).toString();
                documents.add(new Document(id, content, fields));
            }
            if (starts.isEmpty()) throw new IOException("No rules in knowledge document");
        }
        if (documents.isEmpty()) throw new IOException("No business knowledge documents found");
        String revision = hash(model + "\n" + dimensions + "\n" + documents.stream()
                .map(document -> document.getId() + ":" + document.getMetadata().get("updatedAt"))
                .reduce("", (left, right) -> left + "\n" + right));
        documents.forEach(document -> document.getMetadata().put("revision", revision));
        return new Corpus(List.copyOf(documents), revision);
    }

    private static String field(String metadata, String key) throws IOException {
        var matcher = Pattern.compile("(?m)^" + key + ":\\s*(.+)$").matcher(metadata);
        if (!matcher.find()) throw new IOException("Missing knowledge metadata: " + key);
        return matcher.group(1).trim();
    }

    private static String hash(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public record Corpus(List<Document> documents, String revision) {}
}
