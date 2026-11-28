package org.example.minibuild.resolver;

import org.example.minibuild.core.DescriptorException;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class JsonParser {
    private static final Pattern JSON_NUMBER =
            Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");

    public sealed interface JsonNode permits JsonObject, JsonArray, JsonString, JsonPrimitive {
        int line();
    }

    public record JsonObject(Map<String, JsonNode> fields, int line) implements JsonNode {}
    public record JsonArray(List<JsonNode> elements, int line) implements JsonNode {}
    public record JsonString(String value, int line) implements JsonNode {}
    public record JsonPrimitive(String rawText, int line) implements JsonNode {}

    private record Token(TokenType type, String text, int line) {}
    private enum TokenType { LBRACE, RBRACE, LBRACKET, RBRACKET, COLON, COMMA, STRING, PRIMITIVE }

    private int pos;
    private List<Token> tokens;

    @FunctionalInterface
    public interface LineErrorFactory {
        DescriptorException create(String message, int line, Throwable cause);
    }

    public JsonObject parseObject(String json, LineErrorFactory errorFactory) throws DescriptorException {
        this.tokens = tokenize(json, errorFactory);
        this.pos = 0;
        if (tokens.isEmpty()) {
            throw errorFactory.create("Empty JSON document", 1, null);
        }
        JsonNode root = parseValue(errorFactory);
        if (pos < tokens.size()) {
            Token extra = tokens.get(pos);
            throw errorFactory.create("Unexpected token '" + extra.text() + "'", extra.line(), null);
        }
        if (!(root instanceof JsonObject obj)) {
            throw errorFactory.create("Root JSON value must be an object", root.line(), null);
        }
        return obj;
    }

    private JsonNode parseValue(LineErrorFactory err) throws DescriptorException {
        Token current = peekOrThrow("Unexpected end of JSON input", lastLine(), err);
        return switch (current.type()) {
            case LBRACE -> parseObj(err);
            case LBRACKET -> parseArr(err);
            case STRING -> {
                consume();
                yield new JsonString(current.text(), current.line());
            }
            case PRIMITIVE -> {
                consume();
                yield new JsonPrimitive(current.text(), current.line());
            }
            default -> throw err.create("Unexpected token '" + current.text() + "'", current.line(), null);
        };
    }

    private JsonObject parseObj(LineErrorFactory err) throws DescriptorException {
        int line = consume().line();
        Map<String, JsonNode> fields = new LinkedHashMap<>();
        if (peekIs(TokenType.RBRACE)) {
            consume();
            return new JsonObject(fields, line);
        }
        while (true) {
            Token keyToken = peekOrThrow("Expected string key in JSON object", line, err);
            if (keyToken.type() != TokenType.STRING) {
                throw err.create("Expected string key but found '" + keyToken.text() + "'", keyToken.line(), null);
            }
            consume();
            String key = keyToken.text();

            Token colon = peekOrThrow("Expected ':' after key '" + key + "'", keyToken.line(), err);
            if (colon.type() != TokenType.COLON) {
                throw err.create("Expected ':' after key '" + key + "'", colon.line(), null);
            }
            consume();

            JsonNode value = parseValue(err);
            fields.put(key, value);

            Token next = peekOrThrow("Expected ',' or '}' in JSON object", value.line(), err);
            if (next.type() == TokenType.COMMA) {
                consume();
            } else if (next.type() == TokenType.RBRACE) {
                consume();
                break;
            } else {
                throw err.create("Expected ',' or '}' but found '" + next.text() + "'", next.line(), null);
            }
        }
        return new JsonObject(fields, line);
    }

    private JsonArray parseArr(LineErrorFactory err) throws DescriptorException {
        int line = consume().line();
        List<JsonNode> elements = new ArrayList<>();
        if (peekIs(TokenType.RBRACKET)) {
            consume();
            return new JsonArray(elements, line);
        }
        while (true) {
            JsonNode elem = parseValue(err);
            elements.add(elem);

            Token next = peekOrThrow("Expected ',' or ']' in JSON array", elem.line(), err);
            if (next.type() == TokenType.COMMA) {
                consume();
            } else if (next.type() == TokenType.RBRACKET) {
                consume();
                break;
            } else {
                throw err.create("Expected ',' or ']' but found '" + next.text() + "'", next.line(), null);
            }
        }
        return new JsonArray(elements, line);
    }

    private boolean peekIs(TokenType type) {
        return pos < tokens.size() && tokens.get(pos).type() == type;
    }

    private Token peekOrThrow(String message, int fallbackLine, LineErrorFactory err) throws DescriptorException {
        if (pos >= tokens.size()) {
            throw err.create(message, fallbackLine, null);
        }
        return tokens.get(pos);
    }

    private Token consume() {
        return tokens.get(pos++);
    }

    private int lastLine() {
        return tokens.isEmpty() ? 1 : tokens.get(tokens.size() - 1).line();
    }

    private static char unicodeEscape(String input, int start, int line, LineErrorFactory err)
            throws DescriptorException {
        int value = 0;
        for (int offset = 0; offset < 4; offset++) {
            int index = start + offset;
            if (index >= input.length() || !HexFormat.isHexDigit(input.charAt(index))) {
                throw err.create("Invalid Unicode escape: expected four hexadecimal digits", line, null);
            }
            value = value * 16 + HexFormat.fromHexDigit(input.charAt(index));
        }
        return (char) value;
    }

    private static boolean isJsonWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    private static boolean isPrimitive(String text) {
        return switch (text) {
            case "true", "false", "null" -> true;
            default -> JSON_NUMBER.matcher(text).matches();
        };
    }

    private static List<Token> tokenize(String input, LineErrorFactory err) throws DescriptorException {
        List<Token> out = new ArrayList<>();
        int line = 1;
        int i = 0;
        int n = input.length();

        while (i < n) {
            char c = input.charAt(i);
            if (c == '\r') {
                if (i + 1 < n && input.charAt(i + 1) == '\n') {
                    i++;
                }
                line++;
                i++;
                continue;
            }
            if (c == '\n') {
                line++;
                i++;
                continue;
            }
            if (isJsonWhitespace(c)) {
                i++;
                continue;
            }
            switch (c) {
                case '{' -> { out.add(new Token(TokenType.LBRACE, "{", line)); i++; }
                case '}' -> { out.add(new Token(TokenType.RBRACE, "}", line)); i++; }
                case '[' -> { out.add(new Token(TokenType.LBRACKET, "[", line)); i++; }
                case ']' -> { out.add(new Token(TokenType.RBRACKET, "]", line)); i++; }
                case ':' -> { out.add(new Token(TokenType.COLON, ":", line)); i++; }
                case ',' -> { out.add(new Token(TokenType.COMMA, ",", line)); i++; }
                case '"' -> {
                    int startLine = line;
                    i++;
                    StringBuilder sb = new StringBuilder();
                    boolean closed = false;
                    while (i < n) {
                        char sc = input.charAt(i);
                        if (sc < 0x20) {
                            throw err.create("Unescaped control character in JSON string", line, null);
                        }
                        if (sc == '\\') {
                            if (i + 1 >= n) {
                                throw err.create("Unterminated escape sequence in string", startLine, null);
                            }
                            char esc = input.charAt(i + 1);
                            i += 2;
                            switch (esc) {
                                case '"' -> sb.append('"');
                                case '\\' -> sb.append('\\');
                                case '/' -> sb.append('/');
                                case 'b' -> sb.append('\b');
                                case 'f' -> sb.append('\f');
                                case 'n' -> sb.append('\n');
                                case 'r' -> sb.append('\r');
                                case 't' -> sb.append('\t');
                                case 'u' -> {
                                    sb.append(unicodeEscape(input, i, line, err));
                                    i += 4;
                                }
                                default -> throw err.create("Invalid escape \\" + esc, line, null);
                            }
                        } else if (sc == '"') {
                            closed = true;
                            i++;
                            break;
                        } else {
                            sb.append(sc);
                            i++;
                        }
                    }
                    if (!closed) {
                        throw err.create("Unterminated string literal", startLine, null);
                    }
                    out.add(new Token(TokenType.STRING, sb.toString(), startLine));
                }
                default -> {
                    int start = i;
                    while (i < n) {
                        char pc = input.charAt(i);
                        if (isJsonWhitespace(pc) || "{}[]:,".indexOf(pc) >= 0) {
                            break;
                        }
                        i++;
                    }
                    String text = input.substring(start, i);
                    if (!isPrimitive(text)) {
                        throw err.create("Invalid JSON value: expected true, false, null or a number", line, null);
                    }
                    out.add(new Token(TokenType.PRIMITIVE, text, line));
                }
            }
        }
        return out;
    }
}
