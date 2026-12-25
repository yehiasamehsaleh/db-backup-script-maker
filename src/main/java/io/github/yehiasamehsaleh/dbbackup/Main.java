package io.github.yehiasamehsaleh.dbbackup;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Opens the window when started without options, otherwise works from the command line. */
public final class Main {
    private static final Set<String> VALUE_OPTIONS = Set.of("--engine", "--shell", "--host", "--port", "--user",
            "--database", "--backup-folder", "--tool-folder", "--credentials-file", "--ca-file", "--keep-days", "--output");
    private static final Set<String> FLAGS = Set.of("--allow-unverified-server", "--overwrite");

    static final String USAGE = """
            Writes backup, verify and restore scripts for one database.

            java -jar db-backup-script-maker.jar            opens the window
            java -jar db-backup-script-maker.jar OPTIONS    writes the scripts

            Required:
              --engine mysql|postgresql
              --shell powershell|bash
              --user NAME                  database user that makes the backup
              --database NAME
              --backup-folder PATH         where the script stores backups
              --credentials-file PATH      file that holds the password (you create it)
              --output PATH                where to write the scripts

            Optional:
              --host NAME                  default: localhost
              --port NUMBER                default: 3306 or 5432
              --tool-folder PATH           folder with mysqldump or pg_dump; default: PATH
              --keep-days NUMBER           delete backups older than this; default: 0, keep all
              --ca-file PATH               certificate that proves a remote server's identity
              --allow-unverified-server    use a remote server without --ca-file (not safe)
              --overwrite                  replace scripts that already exist
              --help
            """;

    private Main() {
    }

    public static void main(String[] args) {
        if (args.length == 0 && !GraphicsEnvironment.isHeadless()) {
            MainWindow.open();
            return;
        }
        int code = run(args, System.out, System.err);
        if (code != 0) {
            System.exit(code);
        }
    }

    /** Returns the exit code: 0 for success, 1 when files could not be written, 2 for wrong options. */
    static int run(String[] args, PrintStream out, PrintStream err) {
        if (List.of(args).contains("--help")) {
            out.print(USAGE);
            return 0;
        }
        try {
            Map<String, String> options = parse(args);
            BackupConfig config = toConfig(options);
            Path output = Path.of(required(options, "--output"));
            for (Path file : ScriptWriter.write(config, output, options.containsKey("--overwrite"))) {
                out.println(file);
            }
            return 0;
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            err.println("Use --help to see all options.");
            return 2;
        } catch (FileAlreadyExistsException e) {
            err.println("Already exists: " + e.getMessage() + ". Use --overwrite to replace it.");
            return 1;
        } catch (IOException e) {
            err.println("Could not write the scripts: " + e);
            return 1;
        }
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String name = args[i];
            String value = "";
            if (VALUE_OPTIONS.contains(name)) {
                if (++i == args.length) {
                    throw new IllegalArgumentException(name + " needs a value.");
                }
                value = args[i];
            } else if (!FLAGS.contains(name)) {
                throw new IllegalArgumentException("Unknown option: " + name);
            }
            if (options.put(name, value) != null) {
                throw new IllegalArgumentException(name + " was given twice.");
            }
        }
        return options;
    }

    private static BackupConfig toConfig(Map<String, String> options) {
        Engine engine = choice(Engine.class, options, "--engine");
        return new BackupConfig(
                engine,
                choice(Shell.class, options, "--shell"),
                options.getOrDefault("--host", "localhost"),
                number(options, "--port", engine.defaultPort()),
                required(options, "--user"),
                required(options, "--database"),
                required(options, "--backup-folder"),
                options.getOrDefault("--tool-folder", ""),
                required(options, "--credentials-file"),
                options.getOrDefault("--ca-file", ""),
                options.containsKey("--allow-unverified-server"),
                number(options, "--keep-days", 0));
    }

    private static String required(Map<String, String> options, String name) {
        String value = options.get(name);
        if (value == null) {
            throw new IllegalArgumentException(name + " is required.");
        }
        return value;
    }

    private static int number(Map<String, String> options, String name, int fallback) {
        String value = options.get(name);
        try {
            return value == null ? fallback : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be a whole number.", e);
        }
    }

    private static <E extends Enum<E>> E choice(Class<E> type, Map<String, String> options, String name) {
        String value = required(options, name);
        for (E constant : type.getEnumConstants()) {
            if (constant.name().toLowerCase(Locale.ROOT).equals(value)) {
                return constant;
            }
        }
        throw new IllegalArgumentException("Unknown value for " + name + ": " + value);
    }
}
