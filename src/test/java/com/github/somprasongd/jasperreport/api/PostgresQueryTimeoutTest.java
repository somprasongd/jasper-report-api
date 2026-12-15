package com.github.somprasongd.jasperreport.api;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real PostgreSQL in a container (skipped when Docker is not available): queries work and a runaway one is cancelled. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "report.limits.query-timeout=2s")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PostgresQueryTimeoutTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("tenants.default.datasources.pg.url", POSTGRES::getJdbcUrl);
        registry.add("tenants.default.datasources.pg.username", POSTGRES::getUsername);
        registry.add("tenants.default.datasources.pg.password", POSTGRES::getPassword);
        registry.add("tenants.default.datasources.pg.pool-size", () -> 1); // the next report gets the same connection
        registry.add("tenants.default.datasources.pgrw.url", POSTGRES::getJdbcUrl);
        registry.add("tenants.default.datasources.pgrw.username", POSTGRES::getUsername);
        registry.add("tenants.default.datasources.pgrw.password", POSTGRES::getPassword);
        registry.add("tenants.default.datasources.pgrw.pool-size", () -> 1);
        registry.add("tenants.default.datasources.pgrw.read-only", () -> false);
    }

    @Autowired
    MockMvc mvc;

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder render(String url) {
        return post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mainReport\":{\"url\":\"" + url + "\"}}");
    }

    @Test
    void aNormalQueryRenders() throws Exception {
        byte[] pdf = mvc.perform(render("limits/pg_ok.jrxml")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(new PDFTextStripper().getText(doc)).contains("สวัสดี postgres");
        }
    }

    @Test
    void aRunawayQueryIsCancelledAfterTheQueryTimeout() throws Exception {
        long start = System.nanoTime();
        mvc.perform(render("limits/pg_sleep.jrxml")).andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("QUERY_TIMEOUT"));
        assertThat((System.nanoTime() - start) / 1_000_000_000).isLessThan(20); // pg_sleep(60) was stopped, not waited out
    }

    private static int countProbes() throws Exception {
        try (var connection = POSTGRES.createConnection(""); var statement = connection.createStatement()) {
            statement.execute("create table if not exists guard_probe(v text)");
            try (var rows = statement.executeQuery("select count(*) from guard_probe")) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    @Test
    void aReportCannotWriteThroughAReadOnlyDatasource() throws Exception {
        int before = countProbes();
        mvc.perform(render("guards/pg_insert.jrxml")).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("DATABASE_ERROR"));
        assertThat(countProbes()).isEqualTo(before);
        mvc.perform(render("limits/pg_ok.jrxml")).andExpect(status().isOk()); // the connection went back usable
    }

    @Test
    void aReportCanWriteWhereTheDatasourceAllowsIt() throws Exception {
        int before = countProbes();
        mvc.perform(post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mainReport\":{\"url\":\"guards/pg_insert.jrxml\"},\"datasource\":\"pgrw\"}")).andExpect(status().isOk());
        assertThat(countProbes()).isEqualTo(before + 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pg", "pgrw"})
    void aTimeoutChangedByOneReportDoesNotReachTheNext(String datasource) throws Exception {
        for (String report : new String[] {"pg_show_timeout", "pg_change_timeout", "pg_show_timeout"}) {
            byte[] pdf = mvc.perform(post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"mainReport\":{\"url\":\"guards/" + report + ".jrxml\"},\"datasource\":\"" + datasource + "\"}"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            if (report.equals("pg_show_timeout")) {
                try (PDDocument doc = Loader.loadPDF(pdf)) {
                    assertThat(new PDFTextStripper().getText(doc)).contains("timeout=2s");
                }
            }
        }
    }
}
