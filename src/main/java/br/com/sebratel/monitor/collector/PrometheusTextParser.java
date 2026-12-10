package br.com.sebratel.monitor.collector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Le o formato de texto do Prometheus (o que o {@code /actuator/prometheus} devolve). Linhas de comentario
 * ({@code # HELP}, {@code # TYPE}) e linhas malformadas sao ignoradas: uma metrica estranha nao derruba a coleta.
 */
public final class PrometheusTextParser {

    private PrometheusTextParser() {
    }

    public static List<Sample> parse(String body) {
        List<Sample> samples = new ArrayList<>();
        for (String raw : body.split("\n")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            Sample sample = parseLine(line);
            if (sample != null) {
                samples.add(sample);
            }
        }
        return samples;
    }

    static Sample parseLine(String line) {
        int brace = line.indexOf('{');
        int space = line.indexOf(' ');
        if (space < 0) {
            return null;
        }
        String name;
        Map<String, String> labels;
        int rest;
        if (brace >= 0 && brace < space) {
            name = line.substring(0, brace);
            int close = findClosingBrace(line, brace);
            if (close < 0) {
                return null;
            }
            labels = parseLabels(line.substring(brace + 1, close));
            rest = close + 1;
        } else {
            name = line.substring(0, space);
            labels = Collections.emptyMap();
            rest = space;
        }
        String[] valueAndTimestamp = line.substring(rest).strip().split("\\s+");
        Double value = parseValue(valueAndTimestamp[0]);
        return value == null ? null : new Sample(name, labels, value);
    }

    private static int findClosingBrace(String line, int open) {
        boolean inQuotes = false;
        for (int i = open + 1; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && inQuotes) {
                i++;
            } else if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == '}' && !inQuotes) {
                return i;
            }
        }
        return -1;
    }

    private static Map<String, String> parseLabels(String text) {
        Map<String, String> labels = new HashMap<>();
        int i = 0;
        while (i < text.length()) {
            int eq = text.indexOf('=', i);
            if (eq < 0 || eq + 1 >= text.length() || text.charAt(eq + 1) != '"') {
                break;
            }
            String key = text.substring(i, eq).strip();
            StringBuilder value = new StringBuilder();
            int j = eq + 2;
            while (j < text.length() && text.charAt(j) != '"') {
                char c = text.charAt(j);
                if (c == '\\' && j + 1 < text.length()) {
                    char next = text.charAt(j + 1);
                    value.append(next == 'n' ? '\n' : next);
                    j += 2;
                } else {
                    value.append(c);
                    j++;
                }
            }
            labels.put(key, value.toString());
            i = j + 1;
            while (i < text.length() && (text.charAt(i) == ',' || text.charAt(i) == ' ')) {
                i++;
            }
        }
        return labels;
    }

    private static Double parseValue(String text) {
        return switch (text) {
            case "+Inf" -> Double.POSITIVE_INFINITY;
            case "-Inf" -> Double.NEGATIVE_INFINITY;
            case "NaN" -> Double.NaN;
            default -> {
                try {
                    yield Double.parseDouble(text);
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
        };
    }
}
