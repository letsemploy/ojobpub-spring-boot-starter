package org.letsemploy.ojobpub;

import com.fasterxml.jackson.annotation.JsonValue;

/** Experience level required for the job ({@code experienceLevel}). */
public enum ExperienceLevel {
    JUNIOR("junior"),
    MID("mid"),
    SENIOR("senior"),
    LEAD("lead"),
    MANAGER("manager"),
    DIRECTOR("director"),
    EXECUTIVE("executive");

    private final String value;

    ExperienceLevel(String value) {
        this.value = value;
    }

    /** The value written to the feed. */
    @JsonValue
    public String value() {
        return value;
    }
}
