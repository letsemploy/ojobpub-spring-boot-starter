package org.letsemploy.ojobpub;

import java.math.BigDecimal;

/**
 * Salary range.
 *
 * @param min      minimum amount, at least 0
 * @param max      maximum amount, at least 0
 * @param currency ISO 4217 code, e.g. {@code CHF}
 * @param interval interval the amounts refer to
 */
public record Salary(BigDecimal min, BigDecimal max, String currency, SalaryInterval interval) {}
