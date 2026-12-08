package sample;

public final class Report {
    private Report() {}

    public static String render(Message message) {
        return "Hello, " + message.text() + "!";
    }
}
