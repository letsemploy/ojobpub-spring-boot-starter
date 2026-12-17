package org.letsemploy.ojobpub;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class JobTest {

    private static Job.Builder builder() {
        return Job.builder("Dev", URI.create("https://example.com/j/1"), JobType.PERMANENT, "de", LocalDate.of(2026, 12, 1));
    }

    @Test
    void builderSetsRequiredAndOptionalFields() {
        Job job = builder().location("Bern", "CH").tags("java", "spring").workType(WorkType.ON_SITE).build();

        assertThat(job.title()).isEqualTo("Dev");
        assertThat(job.url()).isEqualTo(URI.create("https://example.com/j/1"));
        assertThat(job.jobType()).isEqualTo(JobType.PERMANENT);
        assertThat(job.language()).isEqualTo("de");
        assertThat(job.publishedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(job.locations()).isEqualTo(List.of(new Location("Bern", "CH")));
        assertThat(job.tags()).isEqualTo(List.of("java", "spring"));
        assertThat(job.workType()).isEqualTo(WorkType.ON_SITE);
        assertThat(job.salary()).isNull();
    }

    @Test
    void builderDefaultsListsToEmpty() {
        Job job = builder().build();

        assertThat(job.locations()).isNotNull().isEmpty();
        assertThat(job.tags()).isNotNull().isEmpty();
    }

    @Test
    void enumsCarryJsonValues() {
        assertThat(WorkType.ON_SITE.value()).isEqualTo("on-site");
        assertThat(JobType.APPRENTICESHIP.value()).isEqualTo("apprenticeship");
        assertThat(SalaryInterval.YEARLY.value()).isEqualTo("yearly");
    }
}
