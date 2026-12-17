package org.letsemploy.ojobpub;

import com.fasterxml.jackson.annotation.JsonValue;

/** Interval of the salary amounts ({@code salary.interval}). */
public enum SalaryInterval {
    HOURLY("hourly"),
    DAILY("daily"),
    WEEKLY("weekly"),
    MONTHLY("monthly"),
    YEARLY("yearly");

    private final String value;

    SalaryInterval(String value) {
        this.value = value;
    }

    /** The value written to the feed. */
    @JsonValue
    public String value() {
        return value;
    }
}
