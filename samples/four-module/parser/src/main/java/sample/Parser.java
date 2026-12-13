package sample;

public final class Parser {
    private Parser() {}

    public static Message parse(String input) {
        return new Message(input.strip());
    }
}
