package com.github.somprasongd.jasperreport.api.render;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JRRuntimeException;
import net.sf.jasperreports.engine.JRVirtualizable;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.base.ElementsBlock;
import net.sf.jasperreports.engine.base.VirtualizableElementList;
import net.sf.jasperreports.engine.fill.JRSwapFileVirtualizer;
import net.sf.jasperreports.engine.util.DeepPrintElementCounter;
import net.sf.jasperreports.engine.util.JRSwapFile;

import java.util.List;

/**
 * The swap-file virtualizer, which also stops a fill when one page holds too many elements: rows that take no height
 * never start a new page, so the page limit does not stop them. JasperReports keeps the elements of a page (a
 * sub-report's too) in blocks of 2,000 and registers each block here when it begins, so a page goes at most one block
 * over. {@link #check} counts again when the fill ends, for what does not show here: the contents of a frame of more
 * than 2,000 elements, which JasperReports keeps apart, and fills without a swap file.
 */
final class PageGuard extends JRSwapFileVirtualizer {

    private final long limit;

    /** @param limit elements a page may hold; 0 = no limit */
    PageGuard(int pagesInMemory, JRSwapFile swap, long limit) {
        super(pagesInMemory, swap, true);
        this.limit = limit;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void registerObject(JRVirtualizable object) {
        if (object instanceof ElementsBlock block && block.getPage() != null) {
            List<JRPrintElement> elements = block.getPage().getElements();
            // the page knows this count without reading its elements back from the swap file
            check(elements instanceof VirtualizableElementList list ? list.deepSize() : elements.size(), limit);
        }
        super.registerObject(object);
    }

    /** @throws PageTooFullException when a page of the filled report holds more than {@code limit} elements (0 = no limit) */
    static void check(JasperPrint print, long limit) {
        if (limit > 0) {
            for (JRPrintPage page : print.getPages()) {
                check(DeepPrintElementCounter.count(page.getElements()), limit);
            }
        }
    }

    private static void check(int elements, long limit) {
        if (limit > 0 && elements > limit) {
            throw new PageTooFullException(limit);
        }
    }

    static final class PageTooFullException extends JRRuntimeException {

        PageTooFullException(long limit) {
            super("one page holds more than " + limit + " elements");
        }
    }
}
