package io.github.yehiasamehsaleh.dbbackup;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Everything the scripts need. An instance can only exist with valid values.
 *
 * @param toolFolder folder holding mysqldump or pg_dump; empty means "find it on PATH"
 * @param credentialsFile a MySQL option file or a PostgreSQL password file
 * @param caFile certificate used to check the server's identity; empty turns that check off
 * @param allowUnverifiedServer must be true to use a remote host without a caFile
 * @param keepDays finished backups older than this are deleted; 0 keeps everything
 */
public record BackupConfig(
        Engine engine,
        Shell shell,
        String host,
        int port,
        String user,
        String database,
        String backupFolder,
        String toolFolder,
        String credentialsFile,
        String caFile,
        boolean allowUnverifiedServer,
        int keepDays) {

    static final Pattern DATABASE_NAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_-]{0,62}");
    private static final Pattern USER_NAME = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.@-]{0,62}");
    private static final Pattern HOST_NAME = Pattern.compile("[A-Za-z0-9:][A-Za-z0-9.:-]{0,252}");
    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "::1");
    private static final int MAX_KEEP_DAYS = 36_500;

    /** Lists every problem at once, so a form can show them together. */
    public static final class InvalidConfigException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        InvalidConfigException(List<String> problems) {
            super(String.join(System.lineSeparator(), problems));
        }
    }

    public BackupConfig {
        List<String> problems = new ArrayList<>();
        check(problems, HOST_NAME.matcher(host).matches(), "Host must be a host name or an IP address.");
        check(problems, port >= 1 && port <= 65535, "Port must be between 1 and 65535.");
        check(problems, USER_NAME.matcher(user).matches(),
                "User may contain letters, digits, _ . @ and -, and may not start with a symbol other than _.");
        check(problems, DATABASE_NAME.matcher(database).matches(),
                "Database may contain letters, digits, _ and -, may not start with -, and has at most 63 characters.");
        checkPath(problems, shell, "Backup folder", backupFolder, true);
        checkPath(problems, shell, "Tool folder", toolFolder, false);
        checkPath(problems, shell, "Credentials file", credentialsFile, true);
        checkPath(problems, shell, "CA certificate file", caFile, false);
        check(problems, keepDays >= 0 && keepDays <= MAX_KEEP_DAYS, "Days to keep must be between 0 and 36500.");
        check(problems, LOCAL_HOSTS.contains(host) || !caFile.isEmpty() || allowUnverifiedServer,
                "A remote server needs a CA certificate file to prove its identity. "
                        + "You can allow an unverified server, but someone on the network could then read the data.");
        if (!problems.isEmpty()) {
            throw new InvalidConfigException(problems);
        }
    }

    private static void check(List<String> problems, boolean valid, String message) {
        if (!valid) {
            problems.add(message);
        }
    }

    private static void checkPath(List<String> problems, Shell shell, String label, String path, boolean required) {
        if (path.isEmpty()) {
            check(problems, !required, label + " is required.");
            return;
        }
        check(problems, shell.isAbsolutePath(path), label + " must be a full path for " + shell + ".");
        check(problems, path.chars().noneMatch(Character::isISOControl), label + " contains a control character.");
        check(problems, path.indexOf('"') < 0, label + " may not contain a double quote.");
    }
}
