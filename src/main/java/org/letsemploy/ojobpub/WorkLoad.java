package org.letsemploy.ojobpub;

import java.math.BigDecimal;

/**
 * Expected workload in percent, each 0..100.
 *
 * @param minPercentage minimum, e.g. {@code 80}
 * @param maxPercentage maximum, e.g. {@code 100}
 */
public record WorkLoad(BigDecimal minPercentage, BigDecimal maxPercentage) {}
