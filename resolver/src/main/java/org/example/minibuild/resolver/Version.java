package org.example.minibuild.resolver;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class Version implements Comparable<Version> {
    private final String raw;
    private final List<Integer> segments;

    public Version(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Version must not be blank");
        }
        this.raw = raw.trim();
        String[] parts = this.raw.split("\\.", -1);
        List<Integer> parsed = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty() || !part.matches("\\d+")) {
                throw new IllegalArgumentException("Invalid version segment '" + part + "' in '" + raw + "'");
            }
            parsed.add(Integer.parseInt(part));
        }
        while (parsed.size() > 1 && parsed.getLast() == 0) {
            parsed.removeLast();
        }
        this.segments = List.copyOf(parsed);
    }

    public String raw() {
        return raw;
    }

    @Override
    public int compareTo(Version other) {
        int max = Math.max(this.segments.size(), other.segments.size());
        for (int i = 0; i < max; i++) {
            int a = i < this.segments.size() ? this.segments.get(i) : 0;
            int b = i < other.segments.size() ? other.segments.get(i) : 0;
            if (a != b) {
                return Integer.compare(a, b);
            }
        }
        return 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Version other)) return false;
        return compareTo(other) == 0;
    }

    @Override
    public int hashCode() {
        return Objects.hash(segments);
    }

    @Override
    public String toString() {
        return raw;
    }
}
