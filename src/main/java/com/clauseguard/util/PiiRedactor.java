package com.clauseguard.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PiiRedactor {
    private static final String MASK = "[REDACTED]";
    private static final Pattern PAN = Pattern.compile(
            "(?i)(?<![A-Z0-9])[A-Z]{5}\\d{4}[A-Z](?![A-Z0-9])");
    private static final Pattern INDIAN_PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+?91[\\s().-]?)?[6-9](?:[\\s.-]?\\d){9}(?!\\d)");
    private static final Pattern ACCOUNT_NUMBER = Pattern.compile(
            "(?<![A-Z0-9])(?:\\d[ -]?){8,17}\\d(?![A-Z0-9])");

    private PiiRedactor() {
    }

    public static String redact(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }

        String redacted = replace(PAN, input);
        redacted = replace(INDIAN_PHONE, redacted);
        return replace(ACCOUNT_NUMBER, redacted);
    }

    private static String replace(Pattern pattern, String input) {
        Matcher matcher = pattern.matcher(input);
        return matcher.replaceAll(MASK);
    }
}
