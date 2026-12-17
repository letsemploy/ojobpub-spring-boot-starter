package org.letsemploy.ojobpub.feed;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.letsemploy.ojobpub.Location;

/** The feed's {@code employer} object. {@code location} is always written, as {@code {}} when empty. */
public record Employer(String name, @JsonInclude(JsonInclude.Include.ALWAYS) Location location, String industry, String url) {}
