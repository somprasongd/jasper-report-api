package com.github.somprasongd.jasperreport.api;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ways a report could get around {@code report.limits.*}: one endless page, rows without a height, its own properties. */
@SpringBootTest(properties = {
        "report.limits.max-pages=40",
        "report.limits.max-spreadsheet-pages=60",
        "report.limits.max-elements-per-page=5000"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RenderGuardsTest {

    /** 842pt pages with 20pt margins and 40pt rows: 20 rows a page. */
    private static final int ROWS_PER_PAGE = 20;

    @Autowired
    MockMvc mvc;

    private MockHttpServletResponse render(String report, int rows, String format) throws Exception {
        return mvc.perform(post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mainReport\":{\"url\":\"guards/" + report + ".jrxml\"},\"format\":\"" + format
                        + "\",\"parameters\":[{\"name\":\"rows\",\"value\":\"" + rows + "\"}]}")).andReturn().getResponse();
    }

    private static void assertRefused(MockHttpServletResponse response, String code, String detail) throws Exception {
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as("%.300s", body).isEqualTo(422);
        assertThat(body).contains("\"code\":\"" + code + "\"").contains(detail);
    }

    @Test
    void aReportThatIgnoresPaginationHasTheSamePageLimit() throws Exception {
        assertRefused(render("endless_rows", 60 * ROWS_PER_PAGE, "pdf"), "PAGE_LIMIT_EXCEEDED", "40 pages");
    }

    @Test
    void aReportThatIgnoresPaginationPrintsOnPagesAPdfReaderOpens() throws Exception {
        MockHttpServletResponse response = render("endless_rows", 30 * ROWS_PER_PAGE, "pdf");
        assertThat(response.getStatus()).isEqualTo(200);
        try (PDDocument doc = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(2);
            assertThat(doc.getPages()).allSatisfy(page -> assertThat(page.getMediaBox().getHeight()).isLessThanOrEqualTo(14_400));
            assertThat(new PDFTextStripper().getText(doc)).contains("แถวที่ 1\n").contains("แถวที่ 600");
        }
    }

    @Test
    void aShortReportThatIgnoresPaginationStaysOnOnePage() throws Exception {
        MockHttpServletResponse response = render("endless_rows", 3 * ROWS_PER_PAGE, "pdf");
        try (PDDocument doc = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(doc.getPage(0).getMediaBox().getHeight()).as("the rows, the header and the margins").isEqualTo(2460);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "xlsx"})
    void aSpreadsheetHasItsOwnPageLimit(String format) throws Exception {
        assertThat(render("endless_rows", 55 * ROWS_PER_PAGE, format).getStatus()).isEqualTo(200);
        assertRefused(render("endless_rows", 65 * ROWS_PER_PAGE, format), "PAGE_LIMIT_EXCEEDED", "60 pages");
    }

    @Test
    void aSpreadsheetDoesNotRepeatItsColumnHeader() throws Exception {
        String csv = new String(render("endless_rows", 55 * ROWS_PER_PAGE, "csv").getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv.split("HEADCOL", -1)).hasSize(2);
        assertThat(csv).contains("แถวที่ 1\r\n").contains("แถวที่ 1100");
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "pdf"})
    void groupFootersAtTheBottomStillGetTheirPages(String format) throws Exception {
        MockHttpServletResponse response = render("footer_at_bottom", 100, format);
        assertThat(response.getStatus()).isEqualTo(200);
        if (format.equals("pdf")) {
            try (PDDocument doc = Loader.loadPDF(response.getContentAsByteArray())) {
                assertThat(doc.getNumberOfPages()).isEqualTo(10);
                assertThat(doc.getPage(0).getMediaBox().getHeight()).isEqualTo(842);
            }
        } else {
            String csv = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
            assertThat(csv).contains("แถวที่ 100\r\n");
            assertThat(csv.split("GROUPFOOT", -1)).hasSize(11);
        }
        assertRefused(render("footer_at_bottom", 10 * 61, format), "PAGE_LIMIT_EXCEEDED", format.equals("pdf") ? "40 pages" : "60 pages");
    }

    @Test
    void groupFootersAtTheBottomOfASubreportStillGetTheirPages() throws Exception {
        MockHttpServletResponse response = render("calls_footer_at_bottom", 1, "csv");
        assertThat(response.getStatus()).isEqualTo(200);
        String csv = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).contains("แถวที่ 100\r\n");
        assertThat(csv.split("GROUPFOOT", -1)).hasSize(11);
        assertThat(render("calls_footer_at_bottom", 1, "xlsx").getStatus()).isEqualTo(200);
    }

    @Test
    void aGroupWithoutAFooterDoesNotSplitTheReport() throws Exception {
        try (PDDocument doc = Loader.loadPDF(render("no_footer_at_bottom", 100, "pdf").getContentAsByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "xlsx", "pdf"})
    void aPageAsLongAsItsDataMayHoldMoreElements(String format) throws Exception {
        assertThat(render("one_huge_page", 2_000, format).getStatus()).isEqualTo(200);
    }

    @Test
    void aPaginatedSpreadsheetKeepsTheLimitOfThePdf() throws Exception {
        assertRefused(mvc.perform(post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                .content("{\"mainReport\":{\"url\":\"limits/many_rows.jrxml\"},\"format\":\"csv\"}")).andReturn().getResponse(),
                "PAGE_LIMIT_EXCEEDED", "40 pages");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pdf", "csv"})
    void rowsWithoutAHeightDoNotFillAPageWithoutEnd(String format) throws Exception {
        assertRefused(render("flat_rows", 20_000, format), "PAGE_TOO_FULL", "5000");
        assertThat(render("flat_rows", 4_000, format).getStatus()).isEqualTo(200);
    }

    @Test
    void rowsWithoutAHeightInAFrameDoNotFillAPageWithoutEnd() throws Exception {
        assertRefused(render("flat_list", 20_000, "pdf"), "PAGE_TOO_FULL", "5000");
        assertThat(render("flat_list", 4_000, "pdf").getStatus()).isEqualTo(200);
    }

    @Test
    void aSummaryOfManyRowsStillPrints() throws Exception {
        MockHttpServletResponse response = render("summary_rows", 200_000, "pdf");
        assertThat(response.getStatus()).isEqualTo(200);
        try (PDDocument doc = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(doc.getNumberOfPages()).isEqualTo(1);
            assertThat(new PDFTextStripper().getText(doc)).contains("total=200000");
        }
    }

    @ParameterizedTest
    @CsvSource({
            "own_page_limit, net.sf.jasperreports.governor.max.pages.enabled",
            "own_query_timeout, net.sf.jasperreports.jdbc.query.timeout",
            "own_dataset_timeout, net.sf.jasperreports.jdbc.query.timeout",
            "own_timeout_expression, net.sf.jasperreports.jdbc.query.timeout",
            "calls_subreport_dir, net.sf.jasperreports.governor.timeout",
            "calls_subreport, net.sf.jasperreports.governor.timeout"})
    void aReportCannotSetTheLimitsOfTheServer(String report, String property) throws Exception {
        assertRefused(render(report, 1, "pdf"), "REPORT_COMPILE_FAILED", property);
    }

    @Test
    void validateNamesTheSubreportThatSetsALimit() throws Exception {
        mvc.perform(post("/v1/reports/validate").header("X-API-Key", RenderApiTest.KEY).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mainReport\":{\"url\":\"guards/calls_subreport.jrxml\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings", hasItem(containsString("sub_own_fill_timeout.jrxml: sets net.sf.jasperreports.governor.timeout"))));
    }
}
