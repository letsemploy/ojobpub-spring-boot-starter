package org.letsemploy.ojobpub.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.letsemploy.ojobpub.Job;
import org.letsemploy.ojobpub.JobSource;
import org.letsemploy.ojobpub.JobType;
import org.letsemploy.ojobpub.SchemaAssert;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "ojobpub.employer.name=Acme",
        "ojobpub.employer.location.country=CH",
        "spring.jackson.property-naming-strategy=SNAKE_CASE"})
@AutoConfigureMockMvc
class FeedControllerTest {

    private static final String PATH = "/.well-known/ojobpub.json";

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class App {
        @Bean
        TestSource jobSource() {
            return new TestSource();
        }
    }

    static class TestSource implements JobSource {
        final List<Job> jobs = new ArrayList<>();
        RuntimeException failure;

        @Override
        public List<Job> jobs() {
            if (failure != null) {
                throw failure;
            }
            return jobs;
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    TestSource source;

    @BeforeEach
    void reset() {
        source.failure = null;
        source.jobs.clear();
        source.jobs.add(Job.builder("Dev", URI.create("https://acme.example/jobs/1"), JobType.PERMANENT, "de",
                LocalDate.of(2026, 12, 1)).build());
    }

    @Test
    void servesFeed() throws Exception {
        MvcResult result = mvc.perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/json"))
                .andExpect(header().string("Access-Control-Allow-Origin", "*"))
                .andExpect(header().string("Cache-Control", "public, max-age=900"))
                .andExpect(header().exists("ETag"))
                .andExpect(header().exists("Last-Modified"))
                .andReturn();

        byte[] body = result.getResponse().getContentAsByteArray();
        SchemaAssert.assertValid(body);
        assertThat(new String(body)).contains("\"lastUpdated\"").doesNotContain("last_updated");
    }

    @Test
    void ifNoneMatchGives304() throws Exception {
        String etag = mvc.perform(get(PATH)).andReturn().getResponse().getHeader("ETag");

        mvc.perform(get(PATH).header("If-None-Match", etag)).andExpect(status().isNotModified());
    }

    @Test
    void ifModifiedSinceGives304() throws Exception {
        String lastModified = mvc.perform(get(PATH)).andReturn().getResponse().getHeader("Last-Modified");

        mvc.perform(get(PATH).header("If-Modified-Since", lastModified)).andExpect(status().isNotModified());
    }

    @Test
    void weakIfNoneMatchGives304() throws Exception {
        String etag = mvc.perform(get(PATH)).andReturn().getResponse().getHeader("ETag");

        mvc.perform(get(PATH).header("If-None-Match", "W/" + etag)).andExpect(status().isNotModified());
    }

    @Test
    void sourceFailureGives503() throws Exception {
        source.failure = new IllegalStateException("db down");

        MvcResult result = mvc.perform(get(PATH)).andExpect(status().isServiceUnavailable()).andReturn();

        assertThat(result.getResponse().getContentAsByteArray()).isEmpty();
    }
}
