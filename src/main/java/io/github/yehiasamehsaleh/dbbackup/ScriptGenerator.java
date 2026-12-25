package io.github.yehiasamehsaleh.dbbackup;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Builds the scripts. Each one is a list of quoted settings followed by fixed text
 * from the templates folder. User values only ever appear in the settings, never
 * inside a command, so they cannot add commands of their own.
 */
public final class ScriptGenerator {
    private ScriptGenerator() {
    }

    /** Returns file name to script text, in the order a person would use them. */
    public static Map<String, String> generate(BackupConfig config) {
        String base = config.database() + "-" + config.engine().name().toLowerCase(Locale.ROOT);
        String extension = "." + config.shell().extension();
        Map<String, String> files = new LinkedHashMap<>();
        files.put("backup-" + base + extension, script(config, "head-backup", "common", "connect-{engine}", "verify-{engine}", "backup-{engine}", "backup"));
        files.put("verify-" + base + extension, script(config, "head-verify", "common", "checksum", "verify-{engine}", "verify"));
        files.put("restore-" + base + extension, script(config,
                "head-restore", "common", "checksum", "connect-{engine}", "verify-{engine}", "restore-{engine}", "restore"));
        files.put("SETUP-" + base + ".txt", SetupGuide.write(config, "backup-" + base + extension,
                "verify-" + base + extension, "restore-" + base + extension));
        return files;
    }

    /** Text files use the same encoding as the script beside them. */
    public static byte[] encode(BackupConfig config, String script) {
        return config.shell().encode(script);
    }

    private static String script(BackupConfig config, String head, String... parts) {
        StringBuilder out = new StringBuilder(template(config, head)).append("# Settings\n");
        settings(config).forEach((name, value) -> out.append(config.shell().assign(name, value)).append('\n'));
        for (String part : parts) {
            String name = part.replace("{engine}", config.engine().name().toLowerCase(Locale.ROOT));
            out.append('\n').append(template(config, name));
        }
        return out.toString();
    }

    private static Map<String, String> settings(BackupConfig config) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("DbHost", config.host());
        values.put("DbPort", Integer.toString(config.port()));
        values.put("DbUser", config.user());
        values.put("Database", config.database());
        values.put("BackupFolder", config.backupFolder());
        values.put("ToolFolder", config.toolFolder());
        values.put("CredentialsFile", config.credentialsFile());
        values.put("CaFile", config.caFile());
        values.put("KeepDays", Integer.toString(config.keepDays()));
        values.put("Extension", config.engine().extension());
        return values;
    }

    private static String template(BackupConfig config, String name) {
        String path = "templates/" + config.shell().extension() + "/" + name + "." + config.shell().extension();
        try (InputStream in = ScriptGenerator.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Missing template " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
