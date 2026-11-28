package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** One task bound to a module. Commands are prepared before workers start. */
interface BuildCommand {
    ModuleLayout module();

    /** Empty outputs mean that this command must run every time. */
    List<Path> outputs();

    /** Contribute the command-specific inputs after prerequisite fingerprints. */
    default void fingerprintInputs(Fingerprint hash) throws IOException {}

    /** An ordering constraint such as clean supplies no input to its consumers. */
    default boolean orderOnly() {
        return false;
    }

    /** Checked before the scheduler announces a start, so a skip has no execution interval. */
    default boolean upToDate() throws IOException {
        return false;
    }

    void execute(Consumer<String> log) throws Exception;
}
