package com.github.somprasongd.jasperreport.api.render;

import com.github.somprasongd.jasperreport.api.config.ReportProperties;
import net.sf.jasperreports.engine.JRBand;
import net.sf.jasperreports.engine.JRGroup;
import net.sf.jasperreports.engine.JRSubreport;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.type.FooterPositionEnum;
import net.sf.jasperreports.engine.type.SectionTypeEnum;
import net.sf.jasperreports.engine.util.JRElementsVisitor;
import net.sf.jasperreports.engine.util.JRVisitorSupport;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * How much one render may print. A report with {@code ignorePagination="true"} would otherwise fill a single page
 * without end, so {@code max-pages} would never stop it. It gets pages that hold several of its own:
 * <ul>
 * <li>pdf: as many as fit in the largest page PDF readers open, counted as that many pages of {@code max-pages};</li>
 * <li>xlsx and csv: one page of {@code max-spreadsheet-pages}, because a second page would repeat the column headers
 * in the middle of the data.</li>
 * </ul>
 * Group footers at the bottom of the page start a page for every group even then, so such a report may fill as many
 * pages as the limit says. A sub-report may have them too and is not compiled yet, so a spreadsheet with one gets the
 * same. JasperReports does not hand the page height to the parts of a report book: a book keeps
 * {@code max-pages} and only the elements of a page stop an endless one.
 *
 * @param reportPages   pages of the report that make up the limit, what an error message names; 0 = no limit
 * @param filledPages   pages the fill may produce; 0 = no limit
 * @param maxPageHeight height of a page of a report that ignores pagination; null leaves the page as the report has it
 * @param pageElements  texts, lines and images one page may hold; 0 = no limit
 */
record PageLimits(int reportPages, int filledPages, Integer maxPageHeight, long pageElements) {

    /** PDF 1.x pages are at most 200 inches high; readers refuse or cut longer ones. */
    static final int MAX_PDF_PAGE_HEIGHT = 14_400;

    private static final double A4_AREA = 595.0 * 842.0;

    static PageLimits of(JasperReport report, OutputFormat format, ReportProperties.Limits limits) {
        boolean pdf = format == OutputFormat.PDF;
        int maxPages = Math.max(0, limits.maxPages());
        int maxSpreadsheetPages = Math.max(0, limits.maxSpreadsheetPages());
        int pageHeight = Math.max(1, report.getPageHeight());
        if (report.getSectionType() == SectionTypeEnum.PART) {
            int longest = maxSpreadsheetPages == 0 ? Integer.MAX_VALUE : maxSpreadsheetPages;
            return new PageLimits(maxPages, maxPages, null, elements(report, (long) longest * pageHeight, limits));
        }
        if (!report.isIgnorePagination()) {
            return new PageLimits(maxPages, maxPages, null, elements(report, pageHeight, limits));
        }
        int reportPages = pdf ? maxPages : maxSpreadsheetPages;
        boolean pagePerGroup = hasFooterAtBottom(report);
        int wanted = reportPages == 0 ? Integer.MAX_VALUE : reportPages;
        int pagesInOne = pdf ? pagePerGroup ? 1 : Math.max(1, Math.min(wanted, MAX_PDF_PAGE_HEIGHT / pageHeight)) : wanted;
        int height = (int) Math.min(Integer.MAX_VALUE, (long) pagesInOne * pageHeight);
        int filledPages = pagePerGroup || !pdf && hasSubreport(report) ? reportPages : Math.ceilDiv(reportPages, pagesInOne);
        return new PageLimits(reportPages, filledPages, height, elements(report, height, limits));
    }

    private static boolean hasFooterAtBottom(JasperReport report) {
        if (report.getGroups() != null) {
            for (JRGroup group : report.getGroups()) {
                JRBand[] footer = group.getGroupFooterSection() == null ? null : group.getGroupFooterSection().getBands();
                if (footer != null && footer.length > 0
                        && group.getFooterPosition() != null && group.getFooterPosition() != FooterPositionEnum.NORMAL) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasSubreport(JasperReport report) {
        AtomicBoolean found = new AtomicBoolean();
        JRElementsVisitor.visitReport(report, new JRVisitorSupport() {
            @Override
            public void visitSubreport(JRSubreport subreport) {
                found.set(true);
            }
        });
        return found.get();
    }

    /** {@code max-elements-per-page} is for a page of up to A4; a larger one may hold more, in proportion to its area. */
    private static long elements(JasperReport report, long pageHeight, ReportProperties.Limits limits) {
        double a4Pages = Math.max(1, Math.ceil(report.getPageWidth() * (double) pageHeight / A4_AREA));
        return (long) (a4Pages * Math.max(0, limits.maxElementsPerPage()));
    }
}
