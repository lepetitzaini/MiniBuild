package sample;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;

class ExampleTest {
    @Test
    void greetsTheParsedName() {
        assertEquals("Hello, MiniBuild!", Report.render(Parser.parse("  MiniBuild  ")));
    }
}
