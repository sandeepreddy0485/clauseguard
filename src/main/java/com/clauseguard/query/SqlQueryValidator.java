package com.clauseguard.query;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.JdbcNamedParameter;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

@Component
public class SqlQueryValidator {
    private static final Pattern FORBIDDEN_KEYWORDS = Pattern.compile(
            "\\b(DROP|DELETE|UPDATE|INSERT|ALTER|GRANT|TRUNCATE|CREATE|REVOKE|"
                    + "CALL|COPY|DO|EXECUTE|MERGE|VACUUM|ANALYZE|REFRESH|"
                    + "OR|UNION|INTERSECT|EXCEPT|JOIN|INTO|RETURNING|"
                    + "PG_SLEEP|PG_READ_FILE|PG_READ_BINARY_FILE)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FUNCTION_CALL = Pattern.compile("\\b([A-Z_][A-Z_0-9]*)\\s*\\(",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> ALLOWED_FUNCTIONS = List.of(
            "SUM", "AVG", "COUNT", "MIN", "MAX", "COALESCE", "NULLIF", "ROUND",
            "ABS", "LOWER", "UPPER", "GREATEST", "LEAST", "DATE_TRUNC", "DATE_PART",
            "EXTRACT", "CEIL", "CEILING", "FLOOR", "TRUNC", "POWER", "SQRT", "CAST");

    public String validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw invalid("The generated SQL query is empty");
        }
        String candidate = sql.trim();
        if (!candidate.regionMatches(true, 0, "SELECT", 0, "SELECT".length())) {
            throw invalid("Only a SELECT query is allowed");
        }
        if (candidate.contains(";") || candidate.contains("--")
                || candidate.contains("/*") || candidate.contains("*/")) {
            throw invalid("Semicolons and SQL comments are not allowed");
        }
        if (FORBIDDEN_KEYWORDS.matcher(candidate).find()) {
            throw invalid("The generated SQL contains a forbidden SQL keyword");
        }
        if (hasDisallowedFunction(candidate)) {
            throw invalid("The generated SQL contains a function that is not allowed");
        }

        try {
            Statement statement = CCJSqlParserUtil.parse(candidate);
            if (!(statement instanceof PlainSelect select)) {
                throw invalid("Only a single plain SELECT query is allowed");
            }
            if (!hasOnlyTransactionsTable(statement)) {
                throw invalid("The query may reference only the transactions table");
            }
            if (!hasDocumentScope(select.getWhere())) {
                throw invalid("The query must filter document_id using :documentId");
            }
            if (!candidate.matches("(?is)^\\s*SELECT\\b.*\\bFROM\\s+(?:public\\.)?transactions\\b.*")) {
                throw invalid("The query must select from the transactions table");
            }
            return candidate;
        } catch (QueryException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new QueryException(HttpStatus.BAD_REQUEST,
                    "The generated SQL could not be parsed as a safe SELECT query", exception);
        }
    }

    private boolean hasOnlyTransactionsTable(Statement statement) {
        List<String> tables = new TablesNamesFinder().getTableList(statement);
        return tables.size() == 1
                && tables.get(0).replace("\"", "").toLowerCase(Locale.ROOT)
                .matches("(?:public\\.)?transactions");
    }

    private boolean hasDisallowedFunction(String sql) {
        Matcher matcher = FUNCTION_CALL.matcher(sql);
        while (matcher.find()) {
            if (!ALLOWED_FUNCTIONS.contains(matcher.group(1).toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasDocumentScope(Expression expression) {
        if (expression instanceof Parenthesis parenthesis) {
            return hasDocumentScope(parenthesis.getExpression());
        }
        if (expression instanceof AndExpression and) {
            return hasDocumentScope(and.getLeftExpression())
                    || hasDocumentScope(and.getRightExpression());
        }
        if (!(expression instanceof EqualsTo equality)) {
            return false;
        }
        return isDocumentParameterPair(equality.getLeftExpression(), equality.getRightExpression())
                || isDocumentParameterPair(equality.getRightExpression(), equality.getLeftExpression());
    }

    private boolean isDocumentParameterPair(Expression columnExpression, Expression parameterExpression) {
        return columnExpression instanceof Column column
                && "document_id".equalsIgnoreCase(column.getColumnName())
                && parameterExpression instanceof JdbcNamedParameter parameter
                && "documentId".equals(parameter.getName());
    }

    private QueryException invalid(String message) {
        return new QueryException(HttpStatus.BAD_REQUEST, message);
    }
}
