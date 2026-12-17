package org.letsemploy.ojobpub;

/**
 * A location.
 *
 * @param city    city, e.g. {@code Bern}
 * @param country ISO 3166-1 alpha-2 code, e.g. {@code CH}
 */
public record Location(String city, String country) {}
