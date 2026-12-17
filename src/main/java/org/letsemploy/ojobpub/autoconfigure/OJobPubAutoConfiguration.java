package org.letsemploy.ojobpub.autoconfigure;

import java.time.Clock;
import org.letsemploy.ojobpub.JobSource;
import org.letsemploy.ojobpub.Location;
import org.letsemploy.ojobpub.feed.Employer;
import org.letsemploy.ojobpub.feed.FeedController;
import org.letsemploy.ojobpub.feed.FeedService;
import org.letsemploy.ojobpub.feed.Normalizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.function.RequestPredicates;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

/** Serves the oJobPub feed when the application provides a {@link JobSource} bean. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnBean(JobSource.class)
@ConditionalOnBooleanProperty(name = "ojobpub.enabled", matchIfMissing = true)
@EnableConfigurationProperties(OJobPubProperties.class)
public class OJobPubAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    Normalizer ojobpubNormalizer() {
        return new Normalizer(Clock.systemDefaultZone());
    }

    @Bean
    @ConditionalOnMissingBean
    FeedService ojobpubFeedService(JobSource source, Normalizer normalizer, OJobPubProperties properties) {
        OJobPubProperties.Employer e = properties.getEmployer();
        Employer employer = new Employer(e.getName(), new Location(e.getLocation().getCity(), e.getLocation().getCountry()),
                e.getIndustry(), e.getUrl());
        return new FeedService(source, normalizer, employer, Clock.systemDefaultZone());
    }

    @Bean
    @ConditionalOnMissingBean
    FeedController ojobpubFeedController(FeedService service) {
        return new FeedController(service);
    }

    @Bean
    @ConditionalOnMissingBean(name = "ojobpubRouterFunction")
    RouterFunction<ServerResponse> ojobpubRouterFunction(FeedController controller) {
        // unlike @GetMapping, a functional GET route does not match HEAD; the container drops the body
        return RouterFunctions.route(RequestPredicates.GET(FeedController.PATH).or(RequestPredicates.HEAD(FeedController.PATH)),
                controller::feed);
    }
}
