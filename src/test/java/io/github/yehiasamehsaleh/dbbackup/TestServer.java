package io.github.yehiasamehsaleh.dbbackup;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A temporary database server with its own data folder and port. Installed servers are not touched. */
abstract class TestServer {
    static final String ADMIN_PASSWORD = "Adm1n #\"' pass";
    static final String BACKUP_USER = "backup_user";
    static final String BACKUP_PASSWORD = "b4ckup-pass";

    final Path bin;
    final Path folder;
    final int port;
    final Path ca;

    TestServer(String binVariable, Path folder) throws IOException, InterruptedException {
        String value = System.getenv(binVariable);
        if (value == null) {
            throw new IllegalStateException("Set " + binVariable + " to the folder that holds the database programs.");
        }
        this.bin = Path.of(value);
        this.folder = Files.createDirectories(folder);
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            this.port = socket.getLocalPort();
        }
        this.ca = makeCertificates(folder, "server");
    }

    /** Creates a certificate authority and a certificate for "localhost". Returns the authority's file. */
    static Path makeCertificates(Path folder, String name) throws IOException, InterruptedException {
        String openssl = System.getenv().getOrDefault("TEST_OPENSSL", "openssl");
        Path authority = folder.resolve(name + "-ca.pem");
        Path extensions = Files.writeString(folder.resolve(name + ".ext"), "subjectAltName=DNS:localhost\n");
        String key = folder.resolve(name + "-ca.key").toString();
        String request = folder.resolve(name + ".csr").toString();
        // An own configuration, because OPENSSL_CONF on the computer may belong to another OpenSSL version.
        Path settings = Files.writeString(folder.resolve(name + ".cnf"), """
                [req]
                distinguished_name = name
                x509_extensions = authority
                [name]
                [authority]
                basicConstraints = critical, CA:TRUE
                """);
        Map<String, String> environment = Map.of("MSYS_NO_PATHCONV", "1", "OPENSSL_CONF", settings.toString());
        Commands.mustRun(environment, "", openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2",
                "-subj", "/CN=Test authority " + name, "-keyout", key, "-out", authority.toString());
        Commands.mustRun(environment, "", openssl, "req", "-newkey", "rsa:2048", "-nodes", "-subj", "/CN=localhost",
                "-keyout", folder.resolve(name + ".key").toString(), "-out", request);
        Commands.mustRun(environment, "", openssl, "x509", "-req", "-in", request, "-CA", authority.toString(), "-CAkey", key,
                "-CAcreateserial", "-days", "2", "-extfile", extensions.toString(), "-out", folder.resolve(name + ".crt").toString());
        return authority;
    }

    String program(String name) {
        return bin.resolve(Commands.WINDOWS ? name + ".exe" : name).toString();
    }

    abstract Engine engine();

    abstract String adminUser();

    /** Runs SQL as the administrator and returns the plain result rows. */
    abstract String sql(String database, String sql) throws IOException, InterruptedException;

    abstract void writeCredentials(Path file, String user, String password) throws IOException;

    abstract void createSampleDatabase(String name) throws IOException, InterruptedException;

    /** Describes all content, so two databases with equal content give equal text. */
    abstract String fingerprint(String database) throws IOException, InterruptedException;

    abstract void close() throws IOException, InterruptedException;

    static final class MySql extends TestServer {
        private final Process process;

        MySql(Path folder) throws IOException, InterruptedException {
            super("MYSQL_BIN", folder);
            String data = "--datadir=" + folder.resolve("data");
            Path log = folder.resolve("server.log");
            Commands.mustRun(Map.of(), "", server(), "--no-defaults", "--initialize-insecure", data, "--log-error=" + log);
            List<String> command = new ArrayList<>(List.of(server(), "--no-defaults", data, "--log-error=" + log, "--port=" + port,
                    "--bind-address=127.0.0.1,::1", "--mysqlx=OFF", "--event-scheduler=OFF",
                    "--ssl-ca=" + ca, "--ssl-cert=" + folder.resolve("server.crt"), "--ssl-key=" + folder.resolve("server.key")));
            if (!Commands.WINDOWS) {
                command.add("--socket=" + folder.resolve("s"));
            }
            process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(folder.resolve("out.log").toFile()).start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (Commands.run(Map.of(), "", program("mysqladmin"), "--no-defaults", "--protocol=TCP", "--host=127.0.0.1",
                    "--port=" + port, "--user=root", "status").code() != 0) {
                if (!process.isAlive() || System.nanoTime() > deadline) {
                    process.destroyForcibly();
                    throw new IllegalStateException("MySQL did not start:\n" + Files.readString(log));
                }
                Thread.sleep(200);
            }
            Commands.mustRun(Map.of(), "ALTER USER root@localhost IDENTIFIED BY '" + ADMIN_PASSWORD.replace("'", "''") + "';",
                    program("mysql"), "--no-defaults", "--protocol=TCP", "--host=127.0.0.1", "--port=" + port, "--user=root");
            writeCredentials(folder.resolve("admin.cnf"), "root", ADMIN_PASSWORD);
        }

        /** Linux packages keep mysqld apart from the client programs. */
        private String server() {
            return System.getenv().getOrDefault("MYSQLD", program("mysqld"));
        }

        @Override
        Engine engine() {
            return Engine.MYSQL;
        }

        @Override
        String adminUser() {
            return "root";
        }

        @Override
        String sql(String database, String sql) throws IOException, InterruptedException {
            return Commands.mustRun(Map.of(), sql, program("mysql"), "--defaults-extra-file=" + folder.resolve("admin.cnf"),
                    "--protocol=TCP", "--host=127.0.0.1", "--port=" + port, "--user=root", "--default-character-set=utf8mb4",
                    "--skip-column-names", "--batch", database).replace("\r\n", "\n");
        }

        @Override
        void writeCredentials(Path file, String user, String password) throws IOException {
            Files.writeString(file, "[client]\npassword=\"" + password.replace("\\", "\\\\").replace("\"", "\\\"") + "\"\n");
        }

        @Override
        void createSampleDatabase(String name) throws IOException, InterruptedException {
            sql("mysql", "CREATE DATABASE `" + name + "` CHARACTER SET utf8mb4;");
            sql(name, """
                    CREATE TABLE item (id INT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(200), picture BLOB, price DECIMAL(10,2), seen TIMESTAMP(6) NULL);
                    CREATE TABLE log (item_id INT, FOREIGN KEY (item_id) REFERENCES item (id));
                    INSERT INTO item (name, picture, price, seen) VALUES
                      ('caf\u00e9 \u0645\u0631\u062d\u0628\u0627 \uD83D\uDE00', UNHEX('00010A0D1A27225C80FF'), 12.50, '2026-01-02 03:04:05.123456'),
                      ('quote '' back\\\\slash `tick` $(x)', NULL, NULL, NULL);
                    INSERT INTO item (name, picture) SELECT REPEAT('x', 150), RANDOM_BYTES(1000) FROM information_schema.columns LIMIT 2000;
                    CREATE VIEW priced AS SELECT id, name FROM item WHERE price IS NOT NULL;
                    DELIMITER //
                    CREATE TRIGGER item_added AFTER INSERT ON item FOR EACH ROW BEGIN INSERT INTO log VALUES (NEW.id); END//
                    CREATE PROCEDURE count_items() BEGIN SELECT COUNT(*) FROM item; END//
                    CREATE EVENT tidy ON SCHEDULE EVERY 1 DAY DO BEGIN DELETE FROM log; END//
                    DELIMITER ;
                    """);
            // The same permissions the setup guide asks for.
            sql("mysql", "CREATE USER IF NOT EXISTS '" + BACKUP_USER + "'@'localhost' IDENTIFIED BY '" + BACKUP_PASSWORD + "';"
                    + "GRANT SELECT, SHOW VIEW, TRIGGER, EVENT ON `" + name.replace("_", "\\_") + "`.* TO '" + BACKUP_USER + "'@'localhost';"
                    + "GRANT SHOW_ROUTINE ON *.* TO '" + BACKUP_USER + "'@'localhost';");
        }

        @Override
        String fingerprint(String database) throws IOException, InterruptedException {
            return sql(database, """
                    SELECT COUNT(*), SUM(CRC32(CONCAT_WS('|', id, name, HEX(picture), price, seen))) FROM item;
                    SELECT HEX(name), HEX(picture), price, seen FROM item ORDER BY id LIMIT 2;
                    SELECT COUNT(*) FROM log;
                    SELECT id FROM priced;
                    SELECT routine_name, routine_definition FROM information_schema.routines WHERE routine_schema = DATABASE();
                    SELECT trigger_name, action_statement FROM information_schema.triggers WHERE trigger_schema = DATABASE();
                    SELECT event_name, event_definition FROM information_schema.events WHERE event_schema = DATABASE();
                    SELECT constraint_name FROM information_schema.referential_constraints WHERE constraint_schema = DATABASE();
                    """);
        }

        @Override
        void close() throws IOException, InterruptedException {
            // On Windows mysqld runs as two processes, so it has to be asked to stop.
            sql("mysql", "SHUTDOWN;");
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("MySQL did not stop.");
            }
        }
    }

    static final class PostgreSql extends TestServer {
        PostgreSql(Path folder) throws IOException, InterruptedException {
            super("PG_BIN", folder);
            Path password = Files.writeString(folder.resolve("pw.txt"), ADMIN_PASSWORD + "\n");
            Commands.mustRun(Map.of(), "", program("initdb"), "--pgdata=" + data(), "--username=postgres", "--pwfile=" + password,
                    "--auth=scram-sha-256", "--encoding=UTF8", "--locale=C");
            Path key = folder.resolve("server.key");
            if (!Commands.WINDOWS) {
                key.toFile().setReadable(false, false);
                key.toFile().setReadable(true, true);
            }
            Files.writeString(data().resolve("postgresql.auto.conf"), """
                    port = %d
                    listen_addresses = 'localhost'
                    unix_socket_directories = ''
                    fsync = off
                    ssl = on
                    ssl_cert_file = '%s'
                    ssl_key_file = '%s'
                    """.formatted(port, slashes(folder.resolve("server.crt")), slashes(key)));
            Commands.Result started = Commands.run(Map.of(), "", program("pg_ctl"), "start", "--wait", "--pgdata=" + data(),
                    "--log=" + folder.resolve("server.log"));
            if (started.code() != 0) {
                throw new IllegalStateException("PostgreSQL did not start:\n" + started.output());
            }
            writeCredentials(folder.resolve("admin.pgpass"), "postgres", ADMIN_PASSWORD);
        }

        private Path data() {
            return folder.resolve("data");
        }

        private static String slashes(Path path) {
            return path.toString().replace('\\', '/');
        }

        @Override
        Engine engine() {
            return Engine.POSTGRESQL;
        }

        @Override
        String adminUser() {
            return "postgres";
        }

        @Override
        String sql(String database, String sql) throws IOException, InterruptedException {
            Map<String, String> environment = Map.of("PGPASSFILE", folder.resolve("admin.pgpass").toString(), "PGCLIENTENCODING", "UTF8");
            return Commands.mustRun(environment, sql, program("psql"), "--no-psqlrc", "--no-password", "--host=localhost", "--port=" + port,
                    "--username=postgres", "--dbname=" + database, "--tuples-only", "--no-align", "--quiet", "--set=ON_ERROR_STOP=1").replace("\r\n", "\n");
        }

        @Override
        void writeCredentials(Path file, String user, String password) throws IOException {
            Files.writeString(file, "localhost:" + port + ":*:" + user + ":" + password.replace("\\", "\\\\").replace(":", "\\:") + "\n");
            if (!Commands.WINDOWS) {
                file.toFile().setReadable(false, false);
                file.toFile().setReadable(true, true);
            }
        }

        @Override
        void createSampleDatabase(String name) throws IOException, InterruptedException {
            sql("postgres", "CREATE DATABASE \"" + name + "\";");
            sql(name, """
                    CREATE TABLE item (id SERIAL PRIMARY KEY, name TEXT, picture BYTEA, price NUMERIC(10,2), seen TIMESTAMPTZ);
                    CREATE TABLE log (item_id INT REFERENCES item (id));
                    INSERT INTO item (name, picture, price, seen) VALUES
                      ('caf\u00e9 \u0645\u0631\u062d\u0628\u0627 \uD83D\uDE00', '\\x00010a0d1a27225c80ff', 12.50, '2026-01-02 03:04:05.123456+00'),
                      ('quote '' back\\slash `tick` $(x)', NULL, NULL, NULL);
                    INSERT INTO item (name, picture) SELECT repeat('x', 150), decode(repeat(md5(random()::text), 32), 'hex') FROM generate_series(1, 2000);
                    CREATE VIEW priced AS SELECT id, name FROM item WHERE price IS NOT NULL;
                    CREATE FUNCTION note_item() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN INSERT INTO log VALUES (NEW.id); RETURN NEW; END $$;
                    CREATE TRIGGER item_added AFTER INSERT ON item FOR EACH ROW EXECUTE FUNCTION note_item();
                    """);
            sql("postgres", """
                    DO $$ BEGIN
                      IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '%1$s') THEN
                        CREATE ROLE %1$s LOGIN PASSWORD '%2$s';
                        GRANT pg_read_all_data TO %1$s;
                      END IF;
                    END $$;
                    """.formatted(BACKUP_USER, BACKUP_PASSWORD));
        }

        @Override
        String fingerprint(String database) throws IOException, InterruptedException {
            return sql(database, """
                    SET timezone = 'UTC';
                    SELECT count(*), md5(string_agg(item::text, '|' ORDER BY id)) FROM item;
                    SELECT encode(convert_to(name, 'UTF8'), 'hex'), picture, price, seen FROM item ORDER BY id LIMIT 2;
                    SELECT count(*) FROM log;
                    SELECT id FROM priced;
                    SELECT proname, prosrc FROM pg_proc WHERE proname = 'note_item';
                    SELECT tgname FROM pg_trigger WHERE NOT tgisinternal;
                    SELECT conname FROM pg_constraint WHERE conrelid IN ('item'::regclass, 'log'::regclass) ORDER BY 1;
                    """);
        }

        @Override
        void close() throws IOException, InterruptedException {
            Commands.mustRun(Map.of(), "", program("pg_ctl"), "stop", "--wait", "--mode=immediate", "--pgdata=" + data());
        }
    }
}
