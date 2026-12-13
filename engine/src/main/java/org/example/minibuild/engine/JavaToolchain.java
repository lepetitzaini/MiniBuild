package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Operations used by built-in tasks. Implementations report failure by throwing. */
public interface JavaToolchain {
    void compile(Path source, Path output, List<Path> classpath, Consumer<String> log) throws IOException;
    void test(Path module, Path classes, Path output, List<Path> classpath, Consumer<String> log)
            throws Exception;
    void pack(Path classes, Path jar) throws IOException;
}
