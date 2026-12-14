package dev.flowengine.util;

import java.util.List;
import java.util.Locale;

/**
 * Safe arithmetic evaluator used by the Calculate node.
 *
 * Supports numbers, + - * / %, unary signs, parentheses, and variables:
 * {@code a, b, c...} or {@code input1, input2, input3...}. No JavaScript or
 * reflection is involved.
 */
public final class MathExpression {

    private MathExpression() {
    }

    public static double evaluate(String expression, List<Double> values) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("Expression is empty");
        }
        String normalized = expression
                .replace('×', '*')
                .replace('÷', '/')
                .replace('（', '(')
                .replace('）', ')');
        Parser parser = new Parser(normalized, values);
        double result = parser.parse();
        if (!Double.isFinite(result)) {
            throw new IllegalArgumentException("Result is not a finite number");
        }
        return result;
    }

    private static final class Parser {
        private final String source;
        private final List<Double> values;
        private int position;

        private Parser(String source, List<Double> values) {
            this.source = source;
            this.values = values;
        }

        private double parse() {
            skipWhitespace();
            if (atEnd()) {
                throw error("Expression is empty");
            }
            double value = parseExpression();
            skipWhitespace();
            if (!atEnd()) {
                throw error("Unexpected character '" + source.charAt(position) + "'");
            }
            return value;
        }

        private double parseExpression() {
            double value = parseTerm();
            while (true) {
                skipWhitespace();
                if (match('+')) {
                    value += parseTerm();
                } else if (match('-')) {
                    value -= parseTerm();
                } else {
                    return value;
                }
            }
        }

        private double parseTerm() {
            double value = parseUnary();
            while (true) {
                skipWhitespace();
                if (match('*')) {
                    value *= parseUnary();
                } else if (match('/')) {
                    double divisor = parseUnary();
                    if (divisor == 0.0) {
                        throw error("Division by zero");
                    }
                    value /= divisor;
                } else if (match('%')) {
                    double divisor = parseUnary();
                    if (divisor == 0.0) {
                        throw error("Modulo by zero");
                    }
                    value %= divisor;
                } else {
                    return value;
                }
            }
        }

        private double parseUnary() {
            skipWhitespace();
            if (match('+')) {
                return parseUnary();
            }
            if (match('-')) {
                return -parseUnary();
            }
            return parsePrimary();
        }

        private double parsePrimary() {
            skipWhitespace();
            if (atEnd()) {
                throw error("Expected a number, variable or '('");
            }
            char current = source.charAt(position);
            if (current == '(') {
                position++;
                double value = parseExpression();
                skipWhitespace();
                if (!match(')')) {
                    throw error("Missing closing ')'");
                }
                return value;
            }
            if (Character.isDigit(current) || current == '.') {
                return parseNumber();
            }
            if (Character.isLetter(current) || current == '_') {
                return parseVariable();
            }
            throw error("Unexpected character '" + current + "'");
        }

        private double parseNumber() {
            int start = position;
            boolean digits = false;
            while (!atEnd() && Character.isDigit(source.charAt(position))) {
                position++;
                digits = true;
            }
            if (!atEnd() && source.charAt(position) == '.') {
                position++;
                while (!atEnd() && Character.isDigit(source.charAt(position))) {
                    position++;
                    digits = true;
                }
            }
            if (!digits) {
                throw error("Invalid number");
            }
            if (!atEnd() && (source.charAt(position) == 'e' || source.charAt(position) == 'E')) {
                position++;
                if (!atEnd() && (source.charAt(position) == '+' || source.charAt(position) == '-')) {
                    position++;
                }
                boolean exponentDigits = false;
                while (!atEnd() && Character.isDigit(source.charAt(position))) {
                    position++;
                    exponentDigits = true;
                }
                if (!exponentDigits) {
                    throw error("Invalid exponent");
                }
            }
            try {
                return Double.parseDouble(source.substring(start, position));
            } catch (NumberFormatException e) {
                throw error("Invalid number");
            }
        }

        private double parseVariable() {
            int start = position;
            while (!atEnd() && (Character.isLetterOrDigit(source.charAt(position)) || source.charAt(position) == '_')) {
                position++;
            }
            String name = source.substring(start, position).toLowerCase(Locale.ROOT);
            int index;
            if (name.length() == 1 && name.charAt(0) >= 'a' && name.charAt(0) <= 'z') {
                index = name.charAt(0) - 'a';
            } else if (name.startsWith("input")) {
                index = parseInputIndex(name.substring(5), name);
            } else {
                throw error("Unknown variable '" + name + "'");
            }
            if (index < 0 || index >= values.size()) {
                throw error("Variable '" + name + "' does not match a configured input");
            }
            return values.get(index);
        }

        private int parseInputIndex(String suffix, String name) {
            if (suffix.isEmpty()) {
                throw error("Unknown variable '" + name + "'");
            }
            try {
                int number = Integer.parseInt(suffix);
                if (number < 1) {
                    throw error("Input variables start at input1");
                }
                return number - 1;
            } catch (NumberFormatException e) {
                throw error("Unknown variable '" + name + "'");
            }
        }

        private boolean match(char expected) {
            skipWhitespace();
            if (!atEnd() && source.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private void skipWhitespace() {
            while (!atEnd() && Character.isWhitespace(source.charAt(position))) {
                position++;
            }
        }

        private boolean atEnd() {
            return position >= source.length();
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " (near position " + (position + 1) + ")");
        }
    }
}
