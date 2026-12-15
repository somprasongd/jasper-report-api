package com.github.somprasongd.jasperreport.api;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 0 switches each limit off. */
@SpringBootTest(properties = {
        "report.limits.max-pages=0",
        "report.limits.max-spreadsheet-pages=0",
        "report.limits.max-elements-per-page=0"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NoRenderLimitsTest {

    @Autowired
    MockMvc mvc;

    private byte[] render(String report, int rows, String format) throws Exception {
        MockHttpServletResponse response = mvc.perform(post("/v1/reports/render").header("X-API-Key", RenderApiTest.KEY)
                .contentType(MediaType.APPLICATION_JSON).content("{\"mainReport\":{\"url\":\"" + report + ".jrxml\"},\"format\":\"" + format
                        + "\",\"parameters\":[{\"name\":\"rows\",\"value\":\"" + rows + "\"}]}")).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        return response.getContentAsByteArray();
    }

    @Test
    void pagesHaveNoLimit() throws Exception {
        try (PDDocument doc = Loader.loadPDF(render("limits/paged_rows", 12_000, "pdf"))) {
            assertThat(doc.getNumberOfPages()).isEqualTo(600);
        }
        try (PDDocument doc = Loader.loadPDF(render("guards/endless_rows", 1_000, "pdf"))) {
            assertThat(doc.getNumberOfPages()).as("17 pages of the report in each").isEqualTo(3);
        }
    }

    @Test
    void aSpreadsheetStaysOnOnePage() throws Exception {
        String csv = new String(render("guards/endless_rows", 5_000, "csv"), StandardCharsets.UTF_8);
        assertThat(csv.split("HEADCOL", -1)).hasSize(2);
        assertThat(csv).contains("แถวที่ 5000");
    }

    @Test
    void elementsHaveNoLimit() throws Exception {
        render("guards/flat_rows", 20_000, "pdf");
    }
}
