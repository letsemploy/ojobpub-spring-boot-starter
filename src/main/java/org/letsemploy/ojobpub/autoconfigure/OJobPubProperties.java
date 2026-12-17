package org.letsemploy.ojobpub.autoconfigure;

import org.letsemploy.ojobpub.feed.Normalizer;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

/**
 * {@code ojobpub.*} properties. Validates itself, because Spring MVC brings no Bean Validation
 * implementation that {@code @Validated} would need.
 */
@ConfigurationProperties("ojobpub")
public class OJobPubProperties implements Validator {

    /** Whether to serve the feed. */
    private boolean enabled = true;

    private final Employer employer = new Employer();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Employer getEmployer() {
        return employer;
    }

    @Override
    public boolean supports(Class<?> type) {
        return OJobPubProperties.class.isAssignableFrom(type);
    }

    @Override
    public void validate(Object target, Errors errors) {
        // checked as published: a name of only markup is empty once the normalizer strips it
        String name = Normalizer.text(((OJobPubProperties) target).getEmployer().getName(), Integer.MAX_VALUE);
        if (name.isEmpty()) {
            errors.rejectValue("employer.name", "required", "ojobpub.employer.name must be set");
        } else if (name.codePointCount(0, name.length()) > 255) {
            errors.rejectValue("employer.name", "length", "ojobpub.employer.name must be at most 255 characters");
        }
    }

    public static class Employer {

        /** Employer's name, 1..255 characters. Required. */
        private String name;

        /** Industry, e.g. Software. */
        private String industry;

        /** Employer's main website, e.g. https://www.example.com. */
        private String url;

        private final Location location = new Location();

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getIndustry() {
            return industry;
        }

        public void setIndustry(String industry) {
            this.industry = industry;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public Location getLocation() {
            return location;
        }
    }

    /** Headquarters; also used for jobs without a location. */
    public static class Location {

        /** City, e.g. Zürich. */
        private String city;

        /** ISO 3166-1 alpha-2 country code, e.g. CH. */
        private String country;

        public String getCity() {
            return city;
        }

        public void setCity(String city) {
            this.city = city;
        }

        public String getCountry() {
            return country;
        }

        public void setCountry(String country) {
            this.country = country;
        }
    }
}
