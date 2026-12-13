package org.example.minibuild.engine;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.jar.*;
import java.util.stream.Collectors;
import javax.tools.ToolProvider;

public final class JavaTasks implements JavaToolchain {
    @Override
    public void compile(Path source, Path output, List<Path> cp, Consumer<String> log) throws IOException {
        compileSources(source, output, cp, log);
    }

    static void remove(Path output) throws IOException {
        if (Files.exists(output, LinkOption.NOFOLLOW_LINKS)) {
            try (var paths = Files.walk(output)) {
                for (var file : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    private static String classpath(List<Path> paths) {
        return paths.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
    }

    private boolean compileSources(Path source, Path output, List<Path> cp, Consumer<String> log)
            throws IOException {
        remove(output);
        Files.createDirectories(output);
        if (!Files.isDirectory(source)) {
            return false;
        }
        List<Path> files;
        try (var paths = Files.walk(source)) {
            files = paths.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java"))
                    .sorted().toList();
        }
        if (files.isEmpty()) {
            return false;
        }
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IOException("Java compilation requires a JDK");
        }
        try (var manager = compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8)) {
            var options = List.of("-d", output.toString(), "-classpath",
                    cp.isEmpty() ? output.toString() : classpath(cp), "-proc:none");
            var units = manager.getJavaFileObjectsFromPaths(files);
            var task = compiler.getTask(null, manager, d -> log.accept(d.toString()), options, null, units);
            if (!task.call()) {
                throw new IOException("Compilation failed in " + source);
            }
        }
        return true;
    }

    @Override
    public void test(Path dir, Path classes, Path output, List<Path> cp, Consumer<String> log)
            throws Exception {
        var paths = new ArrayList<>(cp);
        paths.addFirst(classes);
        Path source = dir.resolve("src/test/java");
        if (!Files.isDirectory(source)) {
            remove(output);
            Files.createDirectories(output);
            return;
        }
        var console = Class.forName("org.junit.platform.console.ConsoleLauncher");
        var jar = Path.of(console.getProtectionDomain().getCodeSource().getLocation().toURI());
        paths.add(jar);
        if (compileSources(source, output, paths, log)) {
            paths.addFirst(output);
            var java = Path.of(System.getProperty("java.home"), "bin", "java");
            process(dir, List.of(java.toString(), "-cp", classpath(paths), console.getName(),
                    "execute", "--disable-ansi-colors", "--scan-class-path=" + output), log);
        }
    }

    static void process(Path dir, List<String> command, Consumer<String> log) throws Exception {
        var process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).start();
        try {
            process.getOutputStream().close();
            try (var lines = process.inputReader(StandardCharsets.UTF_8)) {
                String line;
                while ((line = lines.readLine()) != null) {
                    log.accept(line);
                }
            }
            int status = process.waitFor();
            if (status != 0) {
                throw new IOException(command.getFirst() + " exited with " + status);
            }
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    @Override
    public void pack(Path classes, Path output) throws IOException {
        var temp = Files.createTempFile(output.getParent(), "jar-", ".tmp");
        try {
            try (var jar = new JarOutputStream(Files.newOutputStream(temp));
                 var paths = Files.walk(classes)) {
                for (var file : paths.filter(Files::isRegularFile).sorted().toList()) {
                    var entry = new JarEntry(classes.relativize(file).toString().replace(File.separatorChar, '/'));
                    entry.setTime(0);
                    jar.putNextEntry(entry);
                    Files.copy(file, jar);
                    jar.closeEntry();
                }
            }
            try {
                Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
