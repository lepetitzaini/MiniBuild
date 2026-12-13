package org.example.minibuild.resolver;

public final class VersionRange {
    private final String raw;
    private final boolean exact;
    private final Version exactVersion;
    private final boolean lowerInclusive;
    private final Version lowerBound;
    private final boolean upperInclusive;
    private final Version upperBound;

    private VersionRange(
            String raw,
            boolean exact,
            Version exactVersion,
            boolean lowerInclusive,
            Version lowerBound,
            boolean upperInclusive,
            Version upperBound
    ) {
        this.raw = raw;
        this.exact = exact;
        this.exactVersion = exactVersion;
        this.lowerInclusive = lowerInclusive;
        this.lowerBound = lowerBound;
        this.upperInclusive = upperInclusive;
        this.upperBound = upperBound;
    }

    public static VersionRange parse(String expr) {
        if (expr == null || expr.isBlank()) {
            throw new IllegalArgumentException("Version range must not be blank");
        }
        String trimmed = expr.trim();
        boolean startBracket = trimmed.startsWith("[");
        boolean startParen = trimmed.startsWith("(");
        boolean endBracket = trimmed.endsWith("]");
        boolean endParen = trimmed.endsWith(")");

        if ((startBracket || startParen) && (endBracket || endParen)) {
            if (trimmed.length() < 4) {
                throw new IllegalArgumentException("Invalid version range: " + expr);
            }
            String inner = trimmed.substring(1, trimmed.length() - 1);
            String[] bounds = inner.split(",", -1);
            if (bounds.length != 2) {
                throw new IllegalArgumentException("Version range must contain two bounds separated by ',': " + expr);
            }
            String lowRaw = bounds[0].trim();
            String highRaw = bounds[1].trim();
            Version low = lowRaw.isEmpty() ? null : new Version(lowRaw);
            Version high = highRaw.isEmpty() ? null : new Version(highRaw);

            if (low != null && high != null && low.compareTo(high) > 0) {
                throw new IllegalArgumentException("Lower bound exceeds upper bound in range: " + expr);
            }
            return new VersionRange(expr, false, null, startBracket, low, endBracket, high);
        }

        if (startBracket || startParen || endBracket || endParen) {
            throw new IllegalArgumentException("Unmatched range bracket/parenthesis: " + expr);
        }

        return new VersionRange(expr, true, new Version(trimmed), true, null, true, null);
    }

    public boolean contains(Version candidate) {
        if (candidate == null) {
            return false;
        }
        if (exact) {
            return candidate.compareTo(exactVersion) == 0;
        }
        if (lowerBound != null) {
            int cmpLow = candidate.compareTo(lowerBound);
            if (lowerInclusive ? cmpLow < 0 : cmpLow <= 0) {
                return false;
            }
        }
        if (upperBound != null) {
            int cmpHigh = candidate.compareTo(upperBound);
            if (upperInclusive ? cmpHigh > 0 : cmpHigh >= 0) {
                return false;
            }
        }
        return true;
    }

    public boolean contains(String version) {
        return contains(new Version(version));
    }

    public String raw() {
        return raw;
    }
}