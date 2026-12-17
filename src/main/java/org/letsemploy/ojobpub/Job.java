package org.letsemploy.ojobpub;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A job opening. Component names are the oJobPub field names. Values are not validated here: the
 * starter normalizes every job before publishing it and leaves out the ones that stay invalid.
 * Create instances with {@link #builder(String, URI, JobType, String, LocalDate)}.
 */
public record Job(
        String title,
        URI url,
        JobType jobType,
        String language,
        LocalDate publishedAt,
        List<Location> locations,
        String description,
        String category,
        String referenceId,
        LocalDate startDate,
        LocalDate endDate,
        LocalDate applyBefore,
        ExperienceLevel experienceLevel,
        WorkType workType,
        WorkLoad workLoad,
        Salary salary,
        List<String> tags) {

    /**
     * Starts a job with the required fields.
     *
     * @param title       title of the job
     * @param url         absolute URL of the job's full description and application page
     * @param jobType     type of the job
     * @param language    ISO 639-1 code of the description's language, e.g. {@code de}
     * @param publishedAt date the job was first published
     */
    public static Builder builder(String title, URI url, JobType jobType, String language, LocalDate publishedAt) {
        return new Builder(title, url, jobType, language, publishedAt);
    }

    /** Builder for {@link Job}. Without locations, the employer's headquarters is used. */
    public static final class Builder {

        private final String title;
        private final URI url;
        private final JobType jobType;
        private final String language;
        private final LocalDate publishedAt;
        private final List<Location> locations = new ArrayList<>();
        private final List<String> tags = new ArrayList<>();
        private String description;
        private String category;
        private String referenceId;
        private LocalDate startDate;
        private LocalDate endDate;
        private LocalDate applyBefore;
        private ExperienceLevel experienceLevel;
        private WorkType workType;
        private WorkLoad workLoad;
        private Salary salary;

        private Builder(String title, URI url, JobType jobType, String language, LocalDate publishedAt) {
            this.title = title;
            this.url = url;
            this.jobType = jobType;
            this.language = language;
            this.publishedAt = publishedAt;
        }

        /** Adds a location. */
        public Builder location(String city, String country) {
            locations.add(new Location(city, country));
            return this;
        }

        /** Adds locations. */
        public Builder locations(List<Location> locations) {
            this.locations.addAll(locations);
            return this;
        }

        /** Plain-text description; HTML is stripped and it is shortened to 1000 characters. */
        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder category(String category) {
            this.category = category;
            return this;
        }

        /** Your own identifier for the job, e.g. the internal job ID. */
        public Builder referenceId(String referenceId) {
            this.referenceId = referenceId;
            return this;
        }

        public Builder startDate(LocalDate startDate) {
            this.startDate = startDate;
            return this;
        }

        public Builder endDate(LocalDate endDate) {
            this.endDate = endDate;
            return this;
        }

        /** Last day to apply; the job leaves the feed the day after. */
        public Builder applyBefore(LocalDate applyBefore) {
            this.applyBefore = applyBefore;
            return this;
        }

        public Builder experienceLevel(ExperienceLevel experienceLevel) {
            this.experienceLevel = experienceLevel;
            return this;
        }

        public Builder workType(WorkType workType) {
            this.workType = workType;
            return this;
        }

        public Builder workLoad(WorkLoad workLoad) {
            this.workLoad = workLoad;
            return this;
        }

        public Builder salary(Salary salary) {
            this.salary = salary;
            return this;
        }

        /** Adds tags (keywords, skills). At most 16 of at most 28 characters each are published. */
        public Builder tags(String... tags) {
            this.tags.addAll(List.of(tags));
            return this;
        }

        public Job build() {
            return new Job(title, url, jobType, language, publishedAt, List.copyOf(locations), description, category, referenceId,
                    startDate, endDate, applyBefore, experienceLevel, workType, workLoad, salary, List.copyOf(tags));
        }
    }
}
