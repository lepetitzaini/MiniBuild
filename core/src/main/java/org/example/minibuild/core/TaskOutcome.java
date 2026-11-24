package org.example.minibuild.core;

public enum TaskOutcome {
    SUCCEEDED,
    /** Cached inputs and outputs passed validation. */
    SKIPPED,
    FAILED,
    /** A prerequisite failed or was blocked. */
    BLOCKED
}
