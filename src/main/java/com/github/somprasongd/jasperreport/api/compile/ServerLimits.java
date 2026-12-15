package com.github.somprasongd.jasperreport.api.compile;

import net.sf.jasperreports.engine.DatasetPropertyExpression;
import net.sf.jasperreports.engine.JRDataset;
import net.sf.jasperreports.engine.JRPropertiesMap;
import net.sf.jasperreports.engine.JasperReport;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * JasperReports lets a property in a JRXML override the one the server sets, which would switch off
 * {@code report.limits.*} for that report. These belong to the server.
 */
public final class ServerLimits {

    private static final String NAME = "net\\.sf\\.jasperreports\\.(?:governor\\.[\\w.]+|jdbc\\.query\\.timeout)";
    private static final Pattern PROPERTY = Pattern.compile(NAME);
    private static final Pattern IN_JRXML = Pattern.compile("[\"'](" + NAME + ")[\"']");

    private ServerLimits() {
    }

    /** The first property of the report or one of its datasets that would change a limit of the server. */
    static Optional<String> overriddenBy(JasperReport report) {
        Optional<String> found = in(report.getPropertiesMap(), report.getPropertyExpressions()).or(() -> in(report.getMainDataset()));
        if (found.isEmpty() && report.getDatasets() != null) {
            for (JRDataset dataset : report.getDatasets()) {
                found = in(dataset);
                if (found.isPresent()) {
                    break;
                }
            }
        }
        return found;
    }

    private static Optional<String> in(JRDataset dataset) {
        return in(dataset.getPropertiesMap(), dataset.getPropertyExpressions());
    }

    /** A {@code <propertyExpression>} is worked out when the report is filled and overrides the server in the same way. */
    private static Optional<String> in(JRPropertiesMap properties, DatasetPropertyExpression[] expressions) {
        Stream<String> names = properties == null ? Stream.empty() : Arrays.stream(properties.getPropertyNames());
        Stream<String> computed = expressions == null ? Stream.empty() : Arrays.stream(expressions).map(DatasetPropertyExpression::getName);
        return Stream.concat(names, computed).filter(name -> PROPERTY.matcher(name).matches()).findFirst();
    }

    /** The same for the text of a JRXML that is not compiled yet. */
    public static Optional<String> namedIn(String jrxml) {
        Matcher matcher = IN_JRXML.matcher(jrxml);
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }
}
