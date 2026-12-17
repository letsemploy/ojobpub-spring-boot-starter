package org.letsemploy.ojobpub.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.letsemploy.ojobpub.JobSource;
import org.letsemploy.ojobpub.feed.FeedController;
import org.letsemploy.ojobpub.feed.FeedService;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

class OJobPubAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OJobPubAutoConfiguration.class));

    @Configuration(proxyBeanMethods = false)
    static class OneSource {
        @Bean
        JobSource jobSource() {
            return List::of;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TwoSources {
        @Bean
        JobSource first() {
            return List::of;
        }

        @Bean
        JobSource second() {
            return List::of;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class OwnController {
        @Bean
        FeedController myController(FeedService service) {
            return new FeedController(service);
        }
    }

    @Test
    void registersFeedWithJobSourceAndEmployer() {
        runner.withUserConfiguration(OneSource.class).withPropertyValues("ojobpub.employer.name=Acme")
                .run(context -> assertThat(context).hasSingleBean(FeedController.class));
    }

    @Test
    void backsOffWithoutJobSource() {
        runner.withPropertyValues("ojobpub.employer.name=Acme")
                .run(context -> assertThat(context).doesNotHaveBean(FeedController.class));
    }

    @Test
    void backsOffWhenDisabled() {
        runner.withUserConfiguration(OneSource.class).withPropertyValues("ojobpub.employer.name=Acme", "ojobpub.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(FeedController.class));
    }

    @Test
    void failsWithoutEmployerName() {
        runner.withUserConfiguration(OneSource.class)
                .run(context -> assertThat(context).getFailure().rootCause().hasMessageContaining("ojobpub.employer.name must be set"));
    }

    @Test
    void failsWithTwoJobSources() {
        runner.withUserConfiguration(TwoSources.class).withPropertyValues("ojobpub.employer.name=Acme")
                .run(context -> assertThat(context).getFailure().hasStackTraceContaining("JobSource"));
    }

    @Test
    void userBeanWins() {
        runner.withUserConfiguration(OneSource.class, OwnController.class).withPropertyValues("ojobpub.employer.name=Acme")
                .run(context -> assertThat(context).hasSingleBean(FeedController.class).hasBean("myController"));
    }
}
