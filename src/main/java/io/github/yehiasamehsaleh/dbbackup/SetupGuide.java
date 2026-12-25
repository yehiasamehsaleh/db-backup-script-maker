package io.github.yehiasamehsaleh.dbbackup;

/** Writes the plain text instructions that go with a set of scripts. */
final class SetupGuide {
    private SetupGuide() {
    }

    static String write(BackupConfig config, String backup, String verify, String restore) {
        boolean windows = config.shell() == Shell.POWERSHELL;
        String run = windows ? "powershell -NoProfile -ExecutionPolicy RemoteSigned -File " : "bash ";
        String folder = windows ? "C:\\FOLDER-WITH-THESE-SCRIPTS\\" : "/FOLDER-WITH-THESE-SCRIPTS/";
        String example = windows ? "\"C:\\path\\to\\backup." : "\"/path/to/backup.";
        String file = example + config.engine().extension() + "\"";

        return """
                Setup for the %s database "%s"

                1. CREATE THE CREDENTIALS FILE
                The scripts never contain a password. Create this file yourself:

                    %s

                with this content:

                %s
                %s

                2. PERMISSIONS THE BACKUP USER NEEDS
                %s

                3. RUN THE SCRIPTS (from the folder that holds them)
                Back up:   %s%s
                Check:     %s%s %s
                Restore:   %s%s %s NEW_DATABASE_NAME

                Restore always creates a new database, and stops if the name is already in use.
                Practise a restore now. A backup that was never restored is not proven to work.

                4. RUN IT EVERY DAY AT 02:00
                %s

                5. GOOD TO KNOW
                %s
                - Copy finished backups to another machine or an offline disk. A backup on the
                  same disk is lost together with the database.
                - Backup files are not encrypted. Keep the backup folder private.
                - Old backups: %s
                """.formatted(
                config.engine(), config.database(), config.credentialsFile(),
                credentials(config), lockCommand(config), grants(config),
                run, backup, run, verify, file, run, restore, file,
                schedule(config, run, folder + backup),
                notes(config),
                config.keepDays() == 0 ? "never deleted by the script."
                        : "deleted after " + config.keepDays() + " days, only after a new backup succeeded.");
    }

    private static String credentials(BackupConfig config) {
        return switch (config.engine()) {
            case MYSQL -> """
                        [client]
                        password="YOUR-PASSWORD"

                    If the password contains a backslash or a double quote, put a backslash before it.
                    """.stripTrailing();
            case POSTGRESQL -> "    " + config.host().replace(":", "\\:") + ":" + config.port() + ":*:" + config.user() + ":YOUR-PASSWORD\n\nIf the password contains a backslash or a colon, put a backslash before it.";
        };
    }

    private static String lockCommand(BackupConfig config) {
        String file = config.shell().quote(config.credentialsFile());
        return "\nThen make it readable only by you:\n\n    " + switch (config.shell()) {
            case POWERSHELL -> "icacls " + file + " /inheritance:r /grant:r \"${env:USERNAME}:(R,W)\"";
            case BASH -> "chmod 600 " + file;
        };
    }

    private static String grants(BackupConfig config) {
        return switch (config.engine()) {
            case MYSQL -> """
                    Run as an administrator of the server (replace HOST with where the scripts run):

                        GRANT SELECT, SHOW VIEW, TRIGGER, EVENT ON `%s`.* TO '%s'@'HOST';
                        GRANT SHOW_ROUTINE ON *.* TO '%s'@'HOST';

                    Restoring also needs permission to create the new database and its content."""
                    .formatted(config.database().replace("_", "\\_"), config.user(), config.user());
            case POSTGRESQL -> """
                    The user must be able to read every table in the database, and to connect to
                    the "postgres" database. On PostgreSQL 14 and newer, an administrator can run:

                        GRANT pg_read_all_data TO "%s";

                    Restoring also needs permission to create databases."""
                    .formatted(config.user());
        };
    }

    private static String schedule(BackupConfig config, String run, String script) {
        return switch (config.shell()) {
            case POWERSHELL -> "Run this once in Command Prompt:\n\n    schtasks /Create /SC DAILY /ST 02:00 /TN \"Backup "
                    + config.database() + "\" /TR \"" + run + "\\\"" + script + "\\\"\"";
            case BASH -> "Add this line with crontab -e:\n\n    0 2 * * * " + run + "\"" + script + "\"";
        };
    }

    private static String notes(BackupConfig config) {
        return switch (config.engine()) {
            case MYSQL -> """
                    - Tables that use the InnoDB engine are saved at one consistent moment. MyISAM
                      tables are not, so avoid changing them while a backup runs.
                    - MySQL user accounts are not included in the backup.""";
            case POSTGRESQL -> """
                    - The .roles.sql file next to each backup holds the server's roles without
                      passwords. On a new server, run it with psql before restoring.
                    - Use pg_dump of the same version as the server, or newer.""";
        };
    }
}
