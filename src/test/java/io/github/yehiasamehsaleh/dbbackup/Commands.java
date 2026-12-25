package io.github.yehiasamehsaleh.dbbackup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Runs programs and shells for the tests. */
final class Commands {
    static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    record Result(int code, String output) {
    }

    /** A program that runs scripts. {@code TEST_BASH} chooses the Bash to use, because Windows may have several. */
    enum Runner {
        WINDOWS_POWERSHELL(Shell.POWERSHELL, List.of("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File")),
        POWERSHELL_7(Shell.POWERSHELL, List.of("pwsh", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File")),
        BASH(Shell.BASH, List.of(System.getenv().getOrDefault("TEST_BASH", "bash")));

        final Shell shell;
        private final List<String> command;

        Runner(Shell shell, List<String> command) {
            this.shell = shell;
            this.command = command;
        }

        static Stream<Runner> available() {
            return WINDOWS ? Stream.of(values()) : Stream.of(BASH);
        }

        /** Writes a path the way this shell expects it. */
        String path(Path path) {
            String text = path.toAbsolutePath().toString();
            if (shell == Shell.BASH && WINDOWS) {
                return text.replace('\\', '/');
            }
            return text;
        }

        Result run(Path script, String... arguments) throws IOException, InterruptedException {
            return Commands.run(Map.of(), "", Stream.of(command, List.of(path(script)), List.of(arguments))
                    .flatMap(List::stream).toArray(String[]::new));
        }
    }

    private Commands() {
    }

    static Result run(Map<String, String> environment, String input, String... command) throws IOException, InterruptedException {
        Path in = Files.createTempFile("input", ".txt");
        Path out = Files.createTempFile("output", ".txt");
        try {
            Files.writeString(in, input);
            // Files instead of pipes: a server started by the command would keep a pipe open.
            ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectInput(in.toFile()).redirectOutput(out.toFile());
            builder.environment().putAll(environment);
            Process process = builder.start();
            if (!process.waitFor(90, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("Timed out: " + String.join(" ", command));
            }
            return new Result(process.exitValue(), new String(Files.readAllBytes(out), StandardCharsets.UTF_8).strip());
        } finally {
            // Not deleted right away: a server started by the command may still hold them.
            in.toFile().deleteOnExit();
            out.toFile().deleteOnExit();
        }
    }

    static String mustRun(Map<String, String> environment, String input, String... command) throws IOException, InterruptedException {
        Result result = run(environment, input, command);
        if (result.code() != 0) {
            throw new IllegalStateException(command[0] + " failed with " + result.code() + ":\n" + result.output());
        }
        return result.output();
    }
}
