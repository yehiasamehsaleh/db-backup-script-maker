package io.github.yehiasamehsaleh.dbbackup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.yehiasamehsaleh.dbbackup.Commands.Result;
import io.github.yehiasamehsaleh.dbbackup.Commands.Runner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Runs the generated scripts against a real server, in every shell available on this system. */
@Tag("database")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class DatabaseScenarios {
    private static final String DATABASE = "shop-test_1";
    private static final String OLD = "_20200101_000000.";

    private Path temp;
    private TestServer server;
    private String original;
    private final AtomicInteger counter = new AtomicInteger();

    abstract TestServer start(Path folder) throws IOException, InterruptedException;

    static Stream<Runner> runners() {
        return Runner.available();
    }

    @BeforeAll
    void startServer(@TempDir Path folder) throws IOException, InterruptedException {
        temp = folder;
        server = start(temp.resolve("server"));
        server.createSampleDatabase(DATABASE);
        original = server.fingerprint(DATABASE);
        assertTrue(original.contains("2002"), original);
    }

    @AfterAll
    void stopServer() throws IOException, InterruptedException {
        if (server != null) {
            server.close();
        }
    }

    /** One generated set of scripts with its own folder, whose name tries to break the quoting. */
    private final class Setup {
        final Runner runner;
        final Path folder = Files.createDirectories(temp.resolve("O'Brien $(exit 9) & `x` " + counter.incrementAndGet()));
        final Path backups = folder.resolve("back ups");
        final Path scripts = folder.resolve("scripts");
        final Path credentials = folder.resolve("cred's");

        Setup(Runner runner, String user, String password, String caFile, int keepDays) throws IOException {
            this.runner = runner;
            server.writeCredentials(credentials, user, password);
            BackupConfig config = new BackupConfig(server.engine(), runner.shell, "localhost", server.port, user, DATABASE,
                    runner.path(backups), runner.path(server.bin), runner.path(credentials), caFile, false, keepDays);
            ScriptWriter.write(config, scripts, false);
        }

        Result run(String kind, String... arguments) throws IOException, InterruptedException {
            String name = kind + "-" + DATABASE + "-" + server.engine().name().toLowerCase() + "." + runner.shell.extension();
            return runner.run(scripts.resolve(name), arguments);
        }

        Path backUp() throws IOException, InterruptedException {
            Result result = run("backup");
            assertEquals(0, result.code(), result.output());
            List<String> finished = names().stream().filter(name -> name.endsWith("." + server.engine().extension()) && !name.contains(OLD)).toList();
            assertEquals(1, finished.size(), () -> finished.toString());
            return backups.resolve(finished.getFirst());
        }

        Set<String> names() throws IOException {
            if (!Files.exists(backups)) {
                return Set.of();
            }
            try (Stream<Path> files = Files.list(backups)) {
                return files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
            }
        }
    }

    private Setup backupUser(Runner runner, int keepDays) throws IOException {
        return new Setup(runner, TestServer.BACKUP_USER, TestServer.BACKUP_PASSWORD, "", keepDays);
    }

    private Setup admin(Runner runner) throws IOException {
        return new Setup(runner, server.adminUser(), TestServer.ADMIN_PASSWORD, "", 0);
    }

    @ParameterizedTest
    @MethodSource("runners")
    void backupRestoresToEqualContentAndNeverIntoAnExistingDatabase(Runner runner) throws IOException, InterruptedException {
        Setup setup = backupUser(runner, 0);
        Path backup = setup.backUp();
        assertTrue(setup.names().stream().noneMatch(name -> name.contains("partial")), () -> backup.toString());
        assertEquals(server.engine() == Engine.MYSQL ? 2 : 3, setup.names().size());

        Result verified = setup.run("verify", runner.path(backup));
        assertEquals(0, verified.code(), verified.output());

        Setup admin = admin(runner);
        String copy = "copy-" + runner.name().toLowerCase();
        Result restored = admin.run("restore", runner.path(backup), copy);
        assertEquals(0, restored.code(), restored.output());
        assertEquals(original, server.fingerprint(copy));

        // A marker shows whether a second restore into the same name changes anything.
        server.sql(copy, "CREATE TABLE marker (id INT);");
        Result again = admin.run("restore", runner.path(backup), copy);
        assertNotEquals(0, again.code(), again.output());
        assertEquals(original, server.fingerprint(copy));
        assertEquals("0", server.sql(copy, "SELECT COUNT(*) FROM marker;"));

        Result badName = admin.run("restore", runner.path(backup), "x`; DROP DATABASE y");
        assertNotEquals(0, badName.code());
        assertTrue(badName.output().contains("may contain letters"), badName.output());
    }

    @ParameterizedTest
    @MethodSource("runners")
    void verifyFindsChangedAndShortenedFiles(Runner runner) throws IOException, InterruptedException {
        Setup setup = backupUser(runner, 0);
        Path backup = setup.backUp();
        byte[] good = Files.readAllBytes(backup);

        byte[] changed = good.clone();
        changed[changed.length / 2] ^= 1;
        Files.write(backup, changed);
        Result result = setup.run("verify", runner.path(backup));
        assertNotEquals(0, result.code());
        assertTrue(result.output().contains("has changed since the backup"), result.output());

        // A short file whose checksum matches: only the completeness check can find this one.
        byte[] shortened = Arrays.copyOf(good, good.length * 9 / 10);
        Files.write(backup, shortened);
        writeMatchingChecksum(setup, backup, shortened);
        assertNotEquals(0, setup.run("verify", runner.path(backup)).code());

        Files.write(backup, good);
        writeMatchingChecksum(setup, backup, good);
        assertEquals(0, setup.run("verify", runner.path(backup)).code());

        Files.delete(checksumOf(backup));
        assertNotEquals(0, setup.run("verify", runner.path(backup)).code());
    }

    private Path checksumOf(Path backup) {
        return Path.of(backup.toString().replace("." + server.engine().extension(), ".sha256"));
    }

    private void writeMatchingChecksum(Setup setup, Path backup, byte[] content) throws IOException {
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
            Files.writeString(checksumOf(backup), hash + "  " + backup.getFileName() + "\n");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @ParameterizedTest
    @MethodSource("runners")
    void oldBackupsAreDeletedOnlyAfterSuccessAndOnlyOnAnExactNameMatch(Runner runner) throws IOException, InterruptedException {
        String extension = server.engine().extension();
        String yesterday = LocalDate.now().minusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE);
        Set<String> old = Set.of(DATABASE + OLD + extension, DATABASE + OLD + "sha256", DATABASE + OLD + extension + ".partial");
        Set<String> others = Set.of(
                DATABASE + "0" + OLD + extension,
                "my" + DATABASE + OLD + extension,
                DATABASE + "_20200101_000000" + OLD + extension,
                DATABASE + OLD + extension + ".txt",
                DATABASE + "_notes.txt",
                DATABASE + "_" + yesterday + "_000000." + extension);

        Setup failing = new Setup(runner, TestServer.BACKUP_USER, "wrong-password", "", 7);
        createFiles(failing, old, others);
        Set<String> before = failing.names();
        assertNotEquals(0, failing.run("backup").code());
        assertEquals(before, failing.names(), "a failed backup must not add or delete anything");

        Setup working = backupUser(runner, 7);
        createFiles(working, old, others);
        Result result = working.run("backup");
        assertEquals(0, result.code(), result.output());
        Set<String> after = working.names();
        assertTrue(after.containsAll(others), () -> "kept: " + after);
        assertTrue(old.stream().noneMatch(after::contains), () -> "not deleted: " + after);

        Setup keepAll = backupUser(runner, 0);
        createFiles(keepAll, old, others);
        assertEquals(0, keepAll.run("backup").code());
        assertTrue(keepAll.names().containsAll(old));
    }

    private static void createFiles(Setup setup, Set<String> old, Set<String> others) throws IOException {
        Files.createDirectories(setup.backups);
        for (String name : Stream.concat(old.stream(), others.stream()).toList()) {
            Files.writeString(setup.backups.resolve(name), "x");
        }
    }

    @ParameterizedTest
    @MethodSource("runners")
    void caFileProvesTheServerIdentity(Runner runner) throws IOException, InterruptedException {
        Setup right = new Setup(runner, TestServer.BACKUP_USER, TestServer.BACKUP_PASSWORD, runner.path(server.ca), 0);
        right.backUp();

        Path otherAuthority = TestServer.makeCertificates(right.folder, "other");
        Setup wrong = new Setup(runner, TestServer.BACKUP_USER, TestServer.BACKUP_PASSWORD, runner.path(otherAuthority), 0);
        Result result = wrong.run("backup");
        assertNotEquals(0, result.code(), result.output());
        assertTrue(result.output().toLowerCase().contains("certificate"), result.output());
        assertTrue(wrong.names().isEmpty());
    }

    @ParameterizedTest
    @MethodSource("runners")
    void missingCredentialsFileIsExplained(Runner runner) throws IOException, InterruptedException {
        Setup setup = backupUser(runner, 0);
        Files.delete(setup.credentials);
        Result result = setup.run("backup");
        assertNotEquals(0, result.code());
        assertTrue(result.output().contains("Cannot find the credentials file"), result.output());
        assertFalse(Files.exists(setup.backups));
    }
}
