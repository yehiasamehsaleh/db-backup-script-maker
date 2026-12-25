package io.github.yehiasamehsaleh.dbbackup;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.yehiasamehsaleh.dbbackup.Commands.Result;
import io.github.yehiasamehsaleh.dbbackup.Commands.Runner;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigAndScriptTest {
    @TempDir
    Path temp;

    private static BackupConfig config(String host, String user, String database, String backupFolder, String caFile, boolean allow) {
        return new BackupConfig(Engine.MYSQL, Shell.BASH, host, 3306, user, database, backupFolder, "", "/keys/my.cnf", caFile, allow, 0);
    }

    static Stream<Runner> runners() {
        return Runner.available();
    }

    @ParameterizedTest
    @MethodSource("runners")
    void quotedValuesArriveUnchangedAndRunNothing(Runner runner) throws IOException, InterruptedException {
        String value = "a'b''c \u2018d\u2019 \u201Ae\u201B \"f\" $(exit 7) `exit 7` ${HOME} $env:TEMP ; exit 7 # & | \\ caf\u00e9 \uD83D\uDE00 '";
        String print = runner.shell == Shell.BASH
                ? "printf %s \"$Value\" | base64 | tr -d '\\n'\n"
                : "[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Value))\n";
        Path script = temp.resolve("quote." + runner.shell.extension());
        Files.write(script, runner.shell.encode(runner.shell.assign("Value", value) + "\n" + print));
        Result result = runner.run(script);
        assertEquals(0, result.code(), result.output());
        assertEquals(value, new String(Base64.getDecoder().decode(result.output()), StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a b", "a;b", "a`b", "-rf", "a'b", "a\nb", "a/b", "caf\u00e9", "a=b", "\u202Eabc"})
    void unsafeDatabaseNamesAreRefused(String name) {
        assertThrows(BackupConfig.InvalidConfigException.class, () -> config("localhost", "u", name, "/b", "", false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "relative/path", "C:\\x", "/a\nb", "/a\"b"})
    void unsafePathsAreRefused(String path) {
        assertThrows(BackupConfig.InvalidConfigException.class, () -> config("localhost", "u", "d", path, "", false));
    }

    @Test
    void remoteServerNeedsACertificateOrClearPermission() {
        assertThrows(BackupConfig.InvalidConfigException.class, () -> config("db.example.com", "u", "d", "/b", "", false));
        assertDoesNotThrow(() -> config("db.example.com", "u", "d", "/b", "/ca.pem", false));
        assertDoesNotThrow(() -> config("db.example.com", "u", "d", "/b", "", true));
    }

    @Test
    void allProblemsAreListedTogether() {
        String message = assertThrows(BackupConfig.InvalidConfigException.class, () -> config("-h", "", "", "", "", true)).getMessage();
        assertEquals(4, message.lines().count(), message);
    }

    @Test
    void everyCombinationProducesFourFilesWithoutLeftoverPlaceholders() {
        for (Engine engine : Engine.values()) {
            for (Shell shell : Shell.values()) {
                String root = shell == Shell.BASH ? "/data/" : "C:\\data\\";
                BackupConfig config = new BackupConfig(engine, shell, "localhost", engine.defaultPort(), "u", "d", root + "b", "", root + "c", "", false, 5);
                var files = ScriptGenerator.generate(config);
                assertEquals(4, files.size());
                files.forEach((name, text) -> {
                    assertFalse(text.contains("{engine}"), name);
                    assertFalse(name.startsWith("SETUP") && text.contains("%"), name);
                    byte[] bytes = ScriptGenerator.encode(config, text);
                    boolean hasMark = (bytes[0] & 0xff) == 0xEF;
                    assertEquals(shell == Shell.POWERSHELL, hasMark, name);
                    assertEquals(shell == Shell.POWERSHELL, new String(bytes, StandardCharsets.UTF_8).contains("\r\n"), name);
                });
            }
        }
    }

    private record Output(int code, String out, String err) {
    }

    private static Output cli(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Output(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private String[] validArguments(String... extra) {
        List<String> args = new ArrayList<>(List.of("--engine", "postgresql", "--shell", "bash", "--user", "u", "--database", "d",
                "--backup-folder", "/b", "--credentials-file", "/c", "--output", temp.resolve("out").toString()));
        args.addAll(List.of(extra));
        return args.toArray(String[]::new);
    }

    @Test
    void commandLineUsesEveryOptionAndProtectsExistingFiles() throws IOException {
        Output first = cli(validArguments("--host", "db.example.com", "--port", "6000", "--tool-folder", "/t", "--ca-file", "/ca", "--keep-days", "9"));
        assertEquals(0, first.code(), first.err());
        assertEquals(4, first.out().lines().count());
        String script = Files.readString(temp.resolve("out/backup-d-postgresql.sh"));
        for (String line : List.of("DbHost='db.example.com'", "DbPort='6000'", "DbUser='u'", "Database='d'", "BackupFolder='/b'",
                "ToolFolder='/t'", "CredentialsFile='/c'", "CaFile='/ca'", "KeepDays='9'")) {
            assertTrue(script.lines().anyMatch(line::equals), line);
        }

        Output second = cli(validArguments());
        assertEquals(1, second.code());
        assertTrue(second.err().contains("--overwrite"), second.err());
        assertEquals(script, Files.readString(temp.resolve("out/backup-d-postgresql.sh")));

        assertEquals(0, cli(validArguments("--overwrite")).code());
        assertTrue(Files.readString(temp.resolve("out/backup-d-postgresql.sh")).contains("DbPort='5432'"));
        assertEquals(0, cli(validArguments("--overwrite", "--host", "db.example.com", "--allow-unverified-server")).code());
    }

    @ParameterizedTest
    @CsvSource({"--engine oracle, Unknown value for --engine", "--engine mysql --shell bash --port abc, whole number", "--port, needs a value",
            "--nope, Unknown option", "--user x --user y, given twice", "--engine mysql, --shell is required"})
    void wrongOptionsAreExplained(String options, String message) {
        Output result = cli(options.split(" "));
        assertEquals(2, result.code());
        assertTrue(result.err().contains(message), result.err());
    }

    @Test
    void userAndDatabaseMayHaveTheSameName() {
        assertEquals(0, cli(validArguments()).code());
        String[] same = validArguments("--overwrite");
        same[5] = "d";
        assertEquals(0, cli(same).code());
    }

    @Test
    void helpIsPrinted() {
        assertEquals(new Output(0, Main.USAGE, ""), cli("--help"));
    }
}
