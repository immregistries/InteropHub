package org.airahub.interophub.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The places a review question can be put in a hosted guide (rounds design 9:
 * "choosing the place in the guide from its anchors"): its sections and headings
 * with an id, and its explicit anchors, in reading order. InteropHub otherwise never reads a guide's content, and an
 * externally hosted guide has no list, so the page also takes a typed anchor.
 */
public final class GuideAnchors {
    private static final Pattern HEADING = Pattern.compile(
            "<h([1-6])\\b([^>]*)>(.*?)</h\\1\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ID = Pattern.compile("\\bid\\s*=\\s*\"([^\"]*)\"|\\bid\\s*=\\s*'([^']*)'",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SECTION = Pattern.compile(
            "<section\\b([^>]*)>\\s*<h([1-6])\\b[^>]*>(.*?)</h\\2\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern EXPLICIT = Pattern.compile("data-guide-anchor\\s*=\\s*\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,99}$");
    private static final int MAX = 400;

    /** One heading: its anchor, level (1 to 6), and text. */
    public record Heading(String anchor, int level, String text) {
    }

    private GuideAnchors() {
    }

    public static List<Heading> headings(byte[] html) {
        List<Heading> headings = new ArrayList<>();
        if (html == null || html.length == 0) {
            return headings;
        }
        String text = new String(html, StandardCharsets.UTF_8);
        TreeMap<Integer, Heading> found = new TreeMap<>();
        Set<String> seen = new LinkedHashSet<>();
        // build_guide.py (Pandoc): <section id="x" class="level2"><h2>Title</h2>
        Matcher section = SECTION.matcher(text);
        while (section.find()) {
            String anchor = id(section.group(1));
            if (anchor != null && seen.add(anchor)) {
                found.put(section.start(), new Heading(anchor, Integer.parseInt(section.group(2)),
                        label(section.group(3), anchor)));
            }
        }
        Matcher heading = HEADING.matcher(text);
        while (heading.find()) {
            String anchor = id(heading.group(2));
            // The templates' own chrome (the "On this page" rail) uses guide- ids.
            if (anchor != null && !anchor.startsWith("guide-") && seen.add(anchor)) {
                found.put(heading.start(), new Heading(anchor, Integer.parseInt(heading.group(1)),
                        label(heading.group(3), anchor)));
            }
        }
        // Explicit anchors placed by the author: <div data-guide-anchor="x">
        Matcher explicit = EXPLICIT.matcher(text);
        while (explicit.find()) {
            String anchor = explicit.group(1);
            if (VALID.matcher(anchor).matches() && seen.add(anchor)) {
                found.put(explicit.start(), new Heading(anchor, 6, "Anchor: " + anchor));
            }
        }
        for (Heading entry : found.values()) {
            if (headings.size() >= MAX) {
                break;
            }
            headings.add(entry);
        }
        return headings;
    }

    private static String id(String attributes) {
        Matcher id = ID.matcher(attributes);
        if (!id.find()) {
            return null;
        }
        String anchor = id.group(1) != null ? id.group(1) : id.group(2);
        return anchor != null && VALID.matcher(anchor).matches() ? anchor : null;
    }

    private static String label(String inner, String anchor) {
        String label = unescape(TAG.matcher(inner).replaceAll(" ")).replaceAll("\\s+", " ").trim();
        return label.isEmpty() ? anchor : label;
    }

    private static String unescape(String value) {
        return value.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&amp;", "&");
    }
}
