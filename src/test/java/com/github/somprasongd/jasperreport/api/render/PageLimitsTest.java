package com.github.somprasongd.jasperreport.api.render;

import com.github.somprasongd.jasperreport.api.config.ReportProperties;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.design.JasperDesign;
import net.sf.jasperreports.engine.type.SectionTypeEnum;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PageLimitsTest {

    private static ReportProperties.Limits limits(int maxPages, int maxSpreadsheetPages) {
        return new Binder(new MapConfigurationPropertySource(Map.of(
                "report.limits.max-pages", String.valueOf(maxPages),
                "report.limits.max-spreadsheet-pages", String.valueOf(maxSpreadsheetPages),
                "report.limits.max-elements-per-page", "1000"))).bind("report", ReportProperties.class).get().limits();
    }

    private static JasperReport report(int pageHeight, boolean ignorePagination) throws JRException {
        JasperDesign design = new JasperDesign();
        design.setName("limits");
        design.setPageHeight(pageHeight);
        design.setIgnorePagination(ignorePagination);
        return JasperCompileManager.compileReport(design);
    }

    @Test
    void aPaginatedReportKeepsItsPages() throws Exception {
        for (OutputFormat format : OutputFormat.values()) {
            assertThat(PageLimits.of(report(842, false), format, limits(500, 5000))).isEqualTo(new PageLimits(500, 500, null, 1000));
        }
    }

    @Test
    void aPdfPageHoldsWhatFitsIn200Inches() throws Exception {
        assertThat(PageLimits.of(report(842, true), OutputFormat.PDF, limits(500, 5000)))
                .isEqualTo(new PageLimits(500, 30, 17 * 842, 17_000));
    }

    @Test
    void aPdfPageIsNotHigherThanTheWholeLimit() throws Exception {
        assertThat(PageLimits.of(report(842, true), OutputFormat.PDF, limits(3, 5000)))
                .isEqualTo(new PageLimits(3, 1, 3 * 842, 3_000));
    }

    @Test
    void aReportWithPagesOver200InchesKeepsTheirHeight() throws Exception {
        assertThat(PageLimits.of(report(20_000, true), OutputFormat.PDF, limits(500, 5000)))
                .isEqualTo(new PageLimits(500, 500, 20_000, 24_000));
    }

    @Test
    void aLargerPageHoldsMoreElements() throws Exception {
        assertThat(PageLimits.of(report(842 * 10, false), OutputFormat.PDF, limits(500, 5000)).pageElements()).isEqualTo(10_000);
        assertThat(PageLimits.of(report(420, false), OutputFormat.PDF, limits(500, 5000)).pageElements()).isEqualTo(1_000);
    }

    @Test
    void aBookKeepsItsPagesAndMayHoldAnEndlessPart() throws Exception {
        JasperDesign design = new JasperDesign();
        design.setName("book");
        design.setSectionType(SectionTypeEnum.PART);
        design.setIgnorePagination(true);
        assertThat(PageLimits.of(JasperCompileManager.compileReport(design), OutputFormat.PDF, limits(500, 5000)))
                .isEqualTo(new PageLimits(500, 500, null, 5_000_000));
    }

    @Test
    void zeroIsNoLimit() throws Exception {
        assertThat(PageLimits.of(report(842, true), OutputFormat.PDF, limits(0, 0))).isEqualTo(new PageLimits(0, 0, 17 * 842, 17_000));
        PageLimits csv = PageLimits.of(report(842, true), OutputFormat.CSV, limits(0, 0));
        assertThat(csv.maxPageHeight()).isEqualTo(Integer.MAX_VALUE);
        assertThat(csv.reportPages()).isZero();
    }

    @Test
    void aSpreadsheetIsOnePage() throws Exception {
        assertThat(PageLimits.of(report(842, true), OutputFormat.XLSX, limits(500, 5000)))
                .isEqualTo(new PageLimits(5000, 1, 5000 * 842, 5_000_000));
        assertThat(PageLimits.of(report(842, true), OutputFormat.CSV, limits(500, Integer.MAX_VALUE)).maxPageHeight()).isEqualTo(Integer.MAX_VALUE);
    }
}
