package org.letsemploy.ojobpub;

import com.fasterxml.jackson.annotation.JsonValue;

/** Type of the job ({@code jobType}). */
public enum JobType {
    PERMANENT("permanent"),
    CONTRACT("contract"),
    INTERNSHIP("internship"),
    APPRENTICESHIP("apprenticeship"),
    TEMPORARY("temporary"),
    VOLUNTEER("volunteer"),
    FREELANCE("freelance");

    private final String value;

    JobType(String value) {
        this.value = value;
    }

    /** The value written to the feed. */
    @JsonValue
    public String value() {
        return value;
    }
}
