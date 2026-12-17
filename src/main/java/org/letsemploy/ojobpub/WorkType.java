package org.letsemploy.ojobpub;

import com.fasterxml.jackson.annotation.JsonValue;

/** Type of work ({@code workType}). */
public enum WorkType {
    REMOTE("remote"),
    ON_SITE("on-site"),
    HYBRID("hybrid");

    private final String value;

    WorkType(String value) {
        this.value = value;
    }

    /** The value written to the feed. */
    @JsonValue
    public String value() {
        return value;
    }
}
