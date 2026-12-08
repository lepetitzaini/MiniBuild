package sample;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        System.out.println(Report.render(Parser.parse("  MiniBuild  ")));
    }
}
